// SPDX-License-Identifier: AGPL-3.0-only

//! The packet door between OpenVPN and the exit stack on Linux.
//!
//! OpenVPN starts `amyrax-gate` in place of a network adapter (`--dev-node unix:<program>`, tun type "afunix") and
//! gives it one end of a socket pair. That program sends the end here through a private socket file, together with
//! "IFCONFIG <address> <mtu>", and stays connected: when OpenVPN closes its adapter or ends, the program goes too,
//! and this end notices.

use std::collections::HashMap;
use std::ffi::{c_char, CStr};
use std::io::{self, ErrorKind};
use std::net::{Ipv4Addr, SocketAddr};
use std::os::fd::{AsRawFd, FromRawFd, OwnedFd};
use std::os::unix::net::UnixListener as StdListener;
use std::sync::{Arc, LazyLock, Mutex, MutexGuard, PoisonError};
use std::time::Duration;

use route_support::direct_support;
use tokio::net::{UnixDatagram, UnixListener, UnixStream};
use tokio::sync::{mpsc, Notify};

const MAX_MTU: usize = 4096;
const HELLO_TIMEOUT: Duration = Duration::from_secs(5);

struct Gate {
    door: Arc<StdListener>,
    stop: Arc<Notify>,
    serving: bool,
}

#[derive(Default)]
struct Gates {
    last: i64,
    open: HashMap<i64, Gate>,
}

static GATES: LazyLock<Mutex<Gates>> = LazyLock::new(Mutex::default);

fn gates() -> MutexGuard<'static, Gates> {
    GATES.lock().unwrap_or_else(PoisonError::into_inner)
}

fn open(path: &str) -> io::Result<i64> {
    let door = StdListener::bind(path)?;
    door.set_nonblocking(true)?;
    let mut gates = gates();
    gates.last += 1;
    let id = gates.last;
    gates.open.insert(id, Gate { door: Arc::new(door), stop: Arc::default(), serving: false });
    Ok(id)
}

fn parse_hello(message: &[u8]) -> Option<(Ipv4Addr, usize)> {
    let mut fields = std::str::from_utf8(message).ok()?.strip_prefix("IFCONFIG ")?.trim_end().split(' ');
    let address: Ipv4Addr = fields.next()?.parse().ok()?;
    let mtu: usize = fields.next()?.parse().ok()?;
    (!address.is_unspecified() && fields.next().is_none()).then_some((address, mtu.clamp(576, MAX_MTU)))
}

fn take_message(stream: &UnixStream) -> io::Result<(Vec<u8>, Option<OwnedFd>)> {
    let mut text = [0u8; 256];
    let mut control = [0u64; 8];
    let mut part = libc::iovec { iov_base: text.as_mut_ptr().cast(), iov_len: text.len() };
    // SAFETY: every pointer is to a live local; a received descriptor is owned from here on.
    unsafe {
        let mut message: libc::msghdr = std::mem::zeroed();
        message.msg_iov = &mut part;
        message.msg_iovlen = 1;
        message.msg_control = control.as_mut_ptr().cast();
        message.msg_controllen = size_of_val(&control) as _;
        let size = libc::recvmsg(stream.as_raw_fd(), &mut message, libc::MSG_CMSG_CLOEXEC);
        if size < 0 {
            return Err(io::Error::last_os_error());
        }
        let head = libc::CMSG_FIRSTHDR(&message);
        let mut packets = None;
        if !head.is_null() && (*head).cmsg_level == libc::SOL_SOCKET && (*head).cmsg_type == libc::SCM_RIGHTS {
            packets = Some(OwnedFd::from_raw_fd(libc::CMSG_DATA(head).cast::<i32>().read_unaligned()));
        }
        Ok((text[..size as usize].to_vec(), packets))
    }
}

async fn accept(door: &UnixListener) -> io::Result<(UnixStream, UnixDatagram, Ipv4Addr, usize)> {
    loop {
        let (stream, _) = door.accept().await?;
        // The socket lies in a folder only this user can open; this is the second look.
        // SAFETY: takes no arguments and cannot fail.
        if stream.peer_cred()?.uid() != unsafe { libc::geteuid() } {
            continue;
        }
        let hello = tokio::time::timeout(HELLO_TIMEOUT, async {
            loop {
                stream.readable().await?;
                match stream.try_io(tokio::io::Interest::READABLE, || take_message(&stream)) {
                    Err(error) if error.kind() == ErrorKind::WouldBlock => {}
                    result => return result,
                }
            }
        });
        let Ok(Ok((text, Some(packets)))) = hello.await else { continue };
        let Some((address, mtu)) = parse_hello(&text) else { continue };
        let packets = std::os::unix::net::UnixDatagram::from(packets);
        packets.set_nonblocking(true)?;
        return Ok((stream, UnixDatagram::from_std(packets)?, address, mtu));
    }
}

async fn session(life: UnixStream, packets: UnixDatagram, address: Ipv4Addr, mtu: usize, port: u16) -> route_support::error::Result<()> {
    let (incoming, rx) = mpsc::channel(64);
    let (tx, mut outgoing) = mpsc::channel::<Vec<u8>>(64);
    let stack = direct_support::spawn_exit_stack(&address.to_string(), "", mtu, rx, tx)?;
    let listen = SocketAddr::from((Ipv4Addr::LOCALHOST, port));
    let gone = async {
        let mut rest = [0u8; 16];
        loop {
            life.readable().await?;
            match life.try_read(&mut rest) {
                Ok(0) => return Ok(()),
                Err(error) if error.kind() != ErrorKind::WouldBlock => return Ok(()),
                _ => {}
            }
        }
    };
    let receive = async {
        let mut packet = vec![0u8; 65_535];
        loop {
            match packets.recv(&mut packet).await {
                Ok(0) | Err(_) => return Ok(()),
                Ok(size) if incoming.send(packet[..size].to_vec()).await.is_err() => return Ok(()),
                Ok(_) => {}
            }
        }
    };
    let transmit = async {
        while let Some(packet) = outgoing.recv().await {
            if packets.send(&packet).await.is_err() {
                break;
            }
        }
        Ok(())
    };
    tokio::select! {
        r = gone => r,
        r = receive => r,
        r = transmit => r,
        r = direct_support::serve_with_policy(listen, stack, true) => r,
    }
}

fn serve(door: &StdListener, stop: &Notify, port: i32) -> route_support::error::Result<()> {
    let port = u16::try_from(port).ok().filter(|port| *port != 0).ok_or_else(|| io::Error::from(ErrorKind::InvalidInput))?;
    let runtime = tokio::runtime::Builder::new_current_thread().enable_all().build()?;
    runtime.block_on(async {
        let door = UnixListener::from_std(door.try_clone()?)?;
        tokio::select! {
            r = async {
                let (life, packets, address, mtu) = accept(&door).await?;
                session(life, packets, address, mtu, port).await
            } => r,
            _ = stop.notified() => Ok(()),
        }
    })
}

/// # Safety
/// `name` is null or a valid string: the path of a socket file that does not exist yet.
#[no_mangle]
pub unsafe extern "C" fn direct_gate_pipe_open(name: *const c_char) -> i64 {
    if name.is_null() {
        return -1;
    }
    match unsafe { CStr::from_ptr(name) }.to_str() {
        Ok(name) => open(name).unwrap_or(-1),
        Err(_) => -1,
    }
}

/// Carries one life of the adapter; 0 when it has ended in the ordinary way. May be called again after that.
#[no_mangle]
pub extern "C" fn direct_gate_pipe_serve(id: i64, _pid: u32, port: i32) -> i32 {
    let taken = match gates().open.get_mut(&id) {
        Some(gate) if !gate.serving => {
            gate.serving = true;
            Some((gate.door.clone(), gate.stop.clone()))
        }
        _ => None,
    };
    let Some((door, stop)) = taken else { return -1 };
    let result = serve(&door, &stop, port);
    if let Some(gate) = gates().open.get_mut(&id) {
        gate.serving = false;
    }
    if result.is_ok() { 0 } else { -1 }
}

#[no_mangle]
pub extern "C" fn direct_gate_pipe_close(id: i64) {
    if let Some(gate) = gates().open.remove(&id) {
        gate.stop.notify_one();
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::ffi::CString;
    use std::io::{Read, Write};
    use std::net::{TcpListener, TcpStream};
    use std::sync::atomic::{AtomicU32, Ordering};
    use std::thread;
    use std::time::Instant;

    fn new_path() -> String {
        static LAST: AtomicU32 = AtomicU32::new(0);
        let name = format!("gate-test-{}-{}", std::process::id(), LAST.fetch_add(1, Ordering::Relaxed));
        std::env::temp_dir().join(name).to_string_lossy().into_owned()
    }

    fn open_gate(path: &str) -> i64 {
        let path = CString::new(path).unwrap();
        unsafe { direct_gate_pipe_open(path.as_ptr()) }
    }

    fn free_port() -> u16 {
        TcpListener::bind("127.0.0.1:0").unwrap().local_addr().unwrap().port()
    }

    fn knock(path: &str, hello: &str) -> (std::os::unix::net::UnixStream, std::os::unix::net::UnixDatagram) {
        let (ours, theirs) = std::os::unix::net::UnixDatagram::pair().unwrap();
        let stream = std::os::unix::net::UnixStream::connect(path).unwrap();
        let mut control = [0u64; 8];
        let mut part = libc::iovec { iov_base: hello.as_ptr() as *mut _, iov_len: hello.len() };
        unsafe {
            let mut message: libc::msghdr = std::mem::zeroed();
            message.msg_iov = &mut part;
            message.msg_iovlen = 1;
            message.msg_control = control.as_mut_ptr().cast();
            message.msg_controllen = libc::CMSG_SPACE(4) as _;
            let head = libc::CMSG_FIRSTHDR(&message);
            (*head).cmsg_level = libc::SOL_SOCKET;
            (*head).cmsg_type = libc::SCM_RIGHTS;
            (*head).cmsg_len = libc::CMSG_LEN(4) as _;
            libc::CMSG_DATA(head).cast::<i32>().write_unaligned(theirs.as_raw_fd());
            assert_eq!(libc::sendmsg(stream.as_raw_fd(), &message, 0), hello.len() as isize);
        }
        (stream, ours)
    }

    fn browse(port: u16) -> TcpStream {
        let began = Instant::now();
        let mut socket = loop {
            match TcpStream::connect(("127.0.0.1", port)) {
                Ok(socket) => break socket,
                Err(error) => assert!(began.elapsed() < Duration::from_secs(5), "{error}"),
            }
            thread::sleep(Duration::from_millis(10));
        };
        socket.write_all(&[5, 1, 0]).unwrap();
        socket.read_exact(&mut [0u8; 2]).unwrap();
        socket.write_all(&[5, 1, 0, 1, 10, 9, 0, 1, 0, 80]).unwrap();
        socket
    }

    #[test]
    fn packets_cross_the_gate_and_it_can_be_used_again() {
        let (path, port) = (new_path(), free_port());
        let id = open_gate(&path);
        assert!(id > 0);
        for round in 0..3 {
            let server = thread::spawn(move || direct_gate_pipe_serve(id, 0, port.into()));
            let (life, packets) = knock(&path, "IFCONFIG 10.9.0.5 1400\n");
            packets.set_read_timeout(Some(Duration::from_secs(5))).unwrap();
            let browser = browse(port);
            let mut syn = [0u8; 2000];
            let size = packets.recv(&mut syn).unwrap();
            assert_eq!(size, usize::from(u16::from_be_bytes([syn[2], syn[3]])), "one message is one packet");
            assert_eq!((&syn[12..16], &syn[16..20]), (&[10, 9, 0, 5][..], &[10, 9, 0, 1][..]));
            assert_eq!(syn[33] & 0x3f, 0x02, "SYN");
            drop(life);
            assert_eq!(server.join().unwrap(), 0, "round {round}: the end of the program ends the stack");
            drop(browser);
        }
        direct_gate_pipe_close(id);
        assert_eq!(direct_gate_pipe_serve(id, 0, port.into()), -1);
        let _ = std::fs::remove_file(path);
    }

    #[test]
    fn a_wrong_visitor_does_not_end_the_wait_and_close_does() {
        let path = new_path();
        let id = open_gate(&path);
        assert_eq!(open_gate(&path), -1, "a second owner of the same path");
        let server = thread::spawn(move || direct_gate_pipe_serve(id, 0, free_port().into()));
        drop(knock(&path, "IFCONFIG 0.0.0.0 1500"));
        drop(std::os::unix::net::UnixStream::connect(&path).unwrap());
        thread::sleep(Duration::from_millis(200));
        assert!(!server.is_finished());
        direct_gate_pipe_close(id);
        assert_eq!(server.join().unwrap(), 0);
        let _ = std::fs::remove_file(path);
    }

    #[test]
    fn reads_the_first_message() {
        let address = Ipv4Addr::new(10, 211, 1, 5);
        assert_eq!(parse_hello(b"IFCONFIG 10.211.1.5 1500\n"), Some((address, 1500)));
        assert_eq!(parse_hello(b"IFCONFIG 10.211.1.5 200"), Some((address, 576)));
        for wrong in ["", "IFCONFIG", "IFCONFIG 10.211.1.5", "IFCONFIG ::1 1500", "IFCONFIG 10.211.1.5 1500 x"] {
            assert_eq!(parse_hello(wrong.as_bytes()), None, "{wrong}");
        }
    }
}
