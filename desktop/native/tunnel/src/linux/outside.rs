//! Connections that go past the tunnel: their sockets are tied to the real adapter.

use std::io;
use std::net::{Ipv4Addr, SocketAddr, SocketAddrV4, TcpStream, UdpSocket};
use std::os::fd::{AsRawFd, FromRawFd};
use std::time::{Duration, Instant};

use super::net;
use crate::protocol::ADAPTER_NAME;
use crate::relay::{Network, Outside};

const FRESH: Duration = Duration::from_secs(1);
const SERVERS_FRESH: Duration = Duration::from_secs(30);
const SO_BINDTOIFINDEX: libc::c_int = 62;

#[derive(Default)]
pub struct RealNetwork {
    seen: Option<(Instant, Option<Network>)>,
    servers: Option<(Instant, u32, Vec<SocketAddr>)>,
}

impl RealNetwork {
    fn look(&mut self) -> Option<Network> {
        let (name, index) = net::way_out(ADAPTER_NAME)?;
        let known = self.servers.as_ref().is_some_and(|(since, of, _)| *of == index && since.elapsed() < SERVERS_FRESH);
        if !known {
            let found = net::servers_of(&name).into_iter().map(|ip| SocketAddr::new(ip.into(), 53)).collect();
            self.servers = Some((Instant::now(), index, found));
        }
        let servers = self.servers.as_ref().map(|(.., servers)| servers.clone()).unwrap_or_default();
        Some(Network { index, servers })
    }

    fn tie(&mut self, socket: &impl AsRawFd) -> io::Result<()> {
        let network = self.network().ok_or_else(|| io::Error::other("there is no real network"))?;
        set(socket, libc::SOL_SOCKET, SO_BINDTOIFINDEX, network.index as libc::c_int)
    }
}

impl Outside for RealNetwork {
    fn connect(&mut self, to: SocketAddrV4) -> io::Result<TcpStream> {
        // SAFETY: the descriptor is new and owned by the stream; the address is a live local.
        unsafe {
            let fd = libc::socket(libc::AF_INET, libc::SOCK_STREAM | libc::SOCK_NONBLOCK | libc::SOCK_CLOEXEC, 0);
            if fd < 0 {
                return Err(io::Error::last_os_error());
            }
            let stream = TcpStream::from_raw_fd(fd);
            self.tie(&stream)?;
            let _ = set(&stream, libc::SOL_SOCKET, libc::SO_KEEPALIVE, 1);
            let _ = set(&stream, libc::IPPROTO_TCP, libc::TCP_KEEPIDLE, 120);
            let _ = set(&stream, libc::IPPROTO_TCP, libc::TCP_KEEPINTVL, 10);
            let mut address: libc::sockaddr_in = std::mem::zeroed();
            address.sin_family = libc::AF_INET as libc::sa_family_t;
            address.sin_port = to.port().to_be();
            address.sin_addr.s_addr = u32::from_ne_bytes(to.ip().octets());
            if libc::connect(fd, (&raw const address).cast(), size_of::<libc::sockaddr_in>() as u32) != 0 {
                let error = io::Error::last_os_error();
                if error.raw_os_error() != Some(libc::EINPROGRESS) {
                    return Err(error);
                }
            }
            Ok(stream)
        }
    }

    fn datagrams(&mut self) -> io::Result<UdpSocket> {
        let socket = UdpSocket::bind((Ipv4Addr::UNSPECIFIED, 0))?;
        self.tie(&socket)?;
        socket.set_nonblocking(true)?;
        Ok(socket)
    }

    fn network(&mut self) -> Option<Network> {
        if self.seen.as_ref().is_none_or(|(since, _)| since.elapsed() >= FRESH) {
            let now = self.look();
            self.seen = Some((Instant::now(), now));
        }
        self.seen.as_ref().and_then(|(_, network)| network.clone())
    }
}

fn set(socket: &impl AsRawFd, level: libc::c_int, name: libc::c_int, value: libc::c_int) -> io::Result<()> {
    // SAFETY: the pointer is to a live local of the given size.
    let done = unsafe { libc::setsockopt(socket.as_raw_fd(), level, name, (&raw const value).cast(), size_of::<libc::c_int>() as u32) };
    if done == 0 { Ok(()) } else { Err(io::Error::last_os_error()) }
}
