//! The packets of the adapter.

use std::io;
use std::os::fd::{AsRawFd, FromRawFd, OwnedFd};
use std::sync::atomic::{AtomicBool, AtomicU32, Ordering};
use std::sync::Arc;
use std::thread::JoinHandle;

use crate::relay::{Batch, Inlet, Link};

const LARGEST: usize = 65_536;
const PACKETS: usize = 64;

/// Opens the adapter `name`. When it is not there yet, this makes it (needs the right to), and it goes with the
/// last holder of the session.
pub fn open(name: &str) -> io::Result<Session> {
    if name.len() >= libc::IFNAMSIZ {
        return Err(io::ErrorKind::InvalidInput.into());
    }
    // SAFETY: the request is a live local whose name ends with a zero.
    unsafe {
        let fd = libc::open(c"/dev/net/tun".as_ptr(), libc::O_RDWR | libc::O_NONBLOCK | libc::O_CLOEXEC);
        if fd < 0 {
            return Err(io::Error::last_os_error());
        }
        let fd = OwnedFd::from_raw_fd(fd);
        let mut request: libc::ifreq = std::mem::zeroed();
        for (room, sign) in request.ifr_name.iter_mut().zip(name.bytes()) {
            *room = sign as libc::c_char;
        }
        request.ifr_ifru.ifru_flags = (libc::IFF_TUN | libc::IFF_NO_PI) as i16;
        if libc::ioctl(fd.as_raw_fd(), libc::TUNSETIFF, &request) < 0 {
            return Err(io::Error::last_os_error());
        }
        Ok(Session(Arc::new(fd)))
    }
}

#[derive(Clone)]
pub struct Session(Arc<OwnedFd>);

impl Link for Session {
    fn send(&mut self, size: usize, fill: &mut dyn FnMut(&mut [u8])) -> bool {
        let mut room = [0u8; 16_384];
        let mut large = Vec::new();
        let packet = match room.get_mut(..size) {
            Some(room) => room,
            None => {
                large.resize(size, 0);
                &mut large[..]
            }
        };
        fill(packet);
        loop {
            // SAFETY: the slice is alive during the call.
            if unsafe { libc::write(self.0.as_raw_fd(), packet.as_ptr().cast(), packet.len()) } >= 0 {
                return true;
            }
            match io::Error::last_os_error().raw_os_error() {
                Some(libc::EINTR) => {}
                // Only a queue that is full is worth another try; a packet the kernel does not like never gets better.
                Some(libc::EAGAIN | libc::ENOBUFS) => return false,
                _ => return true,
            }
        }
    }
}

pub struct Pump {
    stop: OwnedFd,
    ended: Arc<(AtomicBool, AtomicU32)>,
    thread: Option<JoinHandle<()>>,
}

impl Pump {
    pub fn start(session: Session, inlet: Inlet) -> io::Result<Pump> {
        // SAFETY: a plain call; the descriptor is new and owned from here on.
        let stop = unsafe {
            let fd = libc::eventfd(0, libc::EFD_CLOEXEC | libc::EFD_NONBLOCK);
            if fd < 0 {
                return Err(io::Error::last_os_error());
            }
            OwnedFd::from_raw_fd(fd)
        };
        let ended = Arc::new((AtomicBool::new(false), AtomicU32::new(0)));
        let (told, end) = (stop.as_raw_fd(), ended.clone());
        let thread = std::thread::Builder::new().name("packets".into()).spawn(move || {
            end.1.store(carry(session.0.as_raw_fd(), &inlet, told), Ordering::SeqCst);
            end.0.store(true, Ordering::SeqCst);
        })?;
        Ok(Pump { stop, ended, thread: Some(thread) })
    }

    pub fn has_ended(&self) -> Option<u32> {
        self.ended.0.load(Ordering::SeqCst).then(|| self.ended.1.load(Ordering::SeqCst))
    }
}

impl Drop for Pump {
    fn drop(&mut self) {
        let one = 1u64;
        // SAFETY: eight bytes of a live local, as an eventfd wants them.
        unsafe { libc::write(self.stop.as_raw_fd(), (&raw const one).cast(), 8) };
        if let Some(thread) = self.thread.take() {
            let _ = thread.join();
        }
    }
}

/// Runs until it is told to stop (0) or the adapter fails (the error of the system).
fn carry(adapter: i32, inlet: &Inlet, stop: i32) -> u32 {
    let mut room = vec![0u8; LARGEST];
    loop {
        let mut batch = Batch::default();
        for _ in 0..PACKETS {
            // SAFETY: the buffer is alive during the call.
            let size = unsafe { libc::read(adapter, room.as_mut_ptr().cast(), room.len()) };
            if size > 0 {
                batch.push(&room[..size as usize]);
                if batch.bytes() >= LARGEST {
                    break;
                }
                continue;
            }
            match if size == 0 { None } else { io::Error::last_os_error().raw_os_error() } {
                Some(libc::EAGAIN | libc::EINTR) => break,
                code => return code.unwrap_or(libc::EIO) as u32,
            }
        }
        if !batch.is_empty() {
            if !inlet.push(batch) {
                return 0;
            }
            continue;
        }
        let mut both = [adapter, stop].map(|fd| libc::pollfd { fd, events: libc::POLLIN, revents: 0 });
        // SAFETY: the pointer is to two live entries.
        unsafe { libc::poll(both.as_mut_ptr(), 2, -1) };
        if both[1].revents != 0 {
            return 0;
        }
    }
}
