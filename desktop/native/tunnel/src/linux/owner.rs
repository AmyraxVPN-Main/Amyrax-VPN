//! Which program a connection belongs to. The kernel names the socket, /proc tells who holds it.

use std::collections::VecDeque;
use std::fs;
use std::io;
use std::net::{IpAddr, SocketAddr};
use std::os::fd::{AsRawFd, FromRawFd, OwnedFd};
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::{Duration, Instant};

use crate::packet::TCP;
use crate::relay::{Found, Owner, Owners};

/// Processes that have held a connection lately are asked first: browsers open most of them.
const REMEMBERED: usize = 24;
const OWN_FRESH: Duration = Duration::from_secs(2);

#[derive(Default)]
pub struct Own {
    pub paths: Vec<String>,
    /// While no program goes its own way, only our own ones have to be found.
    pub only_own: bool,
}

#[derive(Clone, Default)]
pub struct Table {
    pub own: Arc<Mutex<Own>>,
    recent: VecDeque<u32>,
    ours: Option<(Instant, Vec<u32>)>,
}

impl Table {
    pub fn own(&self) -> MutexGuard<'_, Own> {
        self.own.lock().unwrap_or_else(|poisoned| poisoned.into_inner())
    }

    fn our_processes(&mut self) -> Vec<u32> {
        if let Some((since, found)) = &self.ours {
            if since.elapsed() < OWN_FRESH {
                return found.clone();
            }
        }
        let own = self.own().paths.clone();
        let is_ours = |id: &u32| *id == std::process::id() || program(*id).is_some_and(|path| own.contains(&small(&path)));
        let found: Vec<u32> = processes().into_iter().filter(is_ours).collect();
        self.ours = Some((Instant::now(), found.clone()));
        found
    }

    fn holder(&mut self, inode: u64) -> Option<u32> {
        let wanted = format!("socket:[{inode}]");
        if let Some(at) = self.recent.iter().position(|id| holds(*id, &wanted)) {
            let id = self.recent.remove(at)?;
            self.recent.push_front(id);
            return Some(id);
        }
        // New programs have high numbers.
        let id = processes().into_iter().rev().find(|id| !self.recent.contains(id) && holds(*id, &wanted))?;
        self.recent.push_front(id);
        self.recent.truncate(REMEMBERED);
        Some(id)
    }
}

impl Owners for Table {
    fn owner(&mut self, proto: u8, from: SocketAddr, to: SocketAddr) -> Found {
        let inode = match if proto == TCP { tcp(from, to) } else { Ok(udp(from)) } {
            Ok(Some(inode)) => inode,
            Ok(None) => return Found::Nobody,
            Err(error) => return Found::Unreadable(error.raw_os_error().unwrap_or(0) as u32),
        };
        if self.own().only_own {
            let wanted = format!("socket:[{inode}]");
            let id = self.our_processes().into_iter().find(|id| holds(*id, &wanted));
            return id.map_or(Found::Nobody, |id| Found::Program(self.describe(id)));
        }
        match self.holder(inode) {
            Some(id) => Found::Program(self.describe(id)),
            // Programs of other users do not show what they hold; their socket is there all the same.
            None => Found::Program(Owner { id: 0, name: "a program of the system".into(), own: false, helper: false, paths: Vec::new() }),
        }
    }

    fn still(&mut self, from: SocketAddr, id: u32) -> bool {
        udp(from).is_some_and(|inode| id == 0 || holds(id, &format!("socket:[{inode}]")))
    }

    fn is_own(&self, owner: &Owner) -> bool {
        owner.id == std::process::id() || owner.paths.iter().any(|path| self.own().paths.contains(path))
    }
}

impl Table {
    fn describe(&self, id: u32) -> Owner {
        let path = program(id);
        let name = path.as_ref().and_then(|path| path.file_name()).map_or_else(|| format!("process {id}"), |name| name.to_string_lossy().into_owned());
        let desktop = fs::read_to_string(format!("/proc/{id}/cgroup")).map(|text| desktop_names(&text)).unwrap_or_default();
        let paths = path.iter().map(|path| small(path)).chain(desktop.into_iter().map(|name| name.to_lowercase())).collect();
        let ourselves = std::env::current_exe().ok();
        let mut owner = Owner { id, name, own: false, helper: path.is_some() && path == ourselves, paths };
        owner.own = self.is_own(&owner);
        owner
    }
}

fn processes() -> Vec<u32> {
    let mut all: Vec<u32> = fs::read_dir("/proc").into_iter().flatten().flatten().filter_map(|entry| entry.file_name().to_str()?.parse().ok()).collect();
    all.sort_unstable();
    all
}

fn small(path: &Path) -> String {
    path.to_string_lossy().to_lowercase()
}

/// The file a process runs. After an update of the program the kernel adds " (deleted)".
fn program(id: u32) -> Option<PathBuf> {
    let path = fs::read_link(format!("/proc/{id}/exe")).ok()?;
    let text = path.to_string_lossy();
    Some(text.strip_suffix(" (deleted)").map_or_else(|| path.clone(), PathBuf::from))
}

fn holds(id: u32, socket: &str) -> bool {
    let files = fs::read_dir(format!("/proc/{id}/fd"));
    files.into_iter().flatten().flatten().any(|file| fs::read_link(file.path()).is_ok_and(|to| to.as_os_str() == socket))
}

/// Desktops start every app in a group of its own, "app-<launcher>-<name>-<number>.scope" or
/// "app-<name>@<number>.service". That tells apps apart that share one file, such as those made with Electron.
pub fn desktop_names(cgroup: &str) -> Vec<String> {
    let group = cgroup.lines().find_map(|line| line.strip_prefix("0::")).unwrap_or_default();
    let Some(unit) = group.rsplit('/').find(|part| part.starts_with("app-") && (part.ends_with(".scope") || part.ends_with(".service"))) else {
        return Vec::new();
    };
    let body = unit.trim_start_matches("app-");
    let body = match body.strip_suffix(".service") {
        Some(service) => service.split('@').next().unwrap_or_default(),
        None => body.trim_end_matches(".scope").rsplit_once('-').map_or("", |(name, _)| name),
    };
    let whole = unescape(body);
    let short = body.split_once('-').map(|(_, name)| unescape(name));
    std::iter::once(whole).chain(short).filter(|name| !name.is_empty()).map(|name| format!("app:{name}")).collect()
}

fn unescape(name: &str) -> String {
    let mut bytes = Vec::new();
    let mut rest = name;
    while let Some(sign) = rest.chars().next() {
        let coded = rest.strip_prefix("\\x").and_then(|code| u8::from_str_radix(code.get(..2)?, 16).ok());
        if let Some(byte) = coded {
            bytes.push(byte);
            rest = &rest[4..];
        } else {
            bytes.extend(&rest.as_bytes()[..sign.len_utf8()]);
            rest = &rest[sign.len_utf8()..];
        }
    }
    String::from_utf8_lossy(&bytes).into_owned()
}

/// The socket with exactly these two ends.
fn tcp(from: SocketAddr, to: SocketAddr) -> io::Result<Option<u64>> {
    const SOCK_DIAG_BY_FAMILY: u16 = 20;
    const REQUEST: usize = 72;
    let mut request = [0u8; REQUEST];
    let family = if from.is_ipv4() { libc::AF_INET } else { libc::AF_INET6 };
    request[..4].copy_from_slice(&(REQUEST as u32).to_ne_bytes());
    request[4..6].copy_from_slice(&SOCK_DIAG_BY_FAMILY.to_ne_bytes());
    request[6..8].copy_from_slice(&(libc::NLM_F_REQUEST as u16).to_ne_bytes());
    request[16] = family as u8;
    request[17] = libc::IPPROTO_TCP as u8;
    request[20..24].copy_from_slice(&u32::MAX.to_ne_bytes());
    request[24..26].copy_from_slice(&from.port().to_be_bytes());
    request[26..28].copy_from_slice(&to.port().to_be_bytes());
    for (at, ip) in [(28, from.ip()), (44, to.ip())] {
        match ip {
            IpAddr::V4(ip) => request[at..at + 4].copy_from_slice(&ip.octets()),
            IpAddr::V6(ip) => request[at..at + 16].copy_from_slice(&ip.octets()),
        }
    }
    request[64..72].fill(0xff); // no cookie
    let mut answer = [0u8; 1024];
    // SAFETY: the descriptor is new and owned; both buffers are alive during the calls.
    let size = unsafe {
        let fd = libc::socket(libc::AF_NETLINK, libc::SOCK_RAW | libc::SOCK_CLOEXEC, libc::NETLINK_SOCK_DIAG);
        if fd < 0 {
            return Err(io::Error::last_os_error());
        }
        let socket = OwnedFd::from_raw_fd(fd);
        if libc::send(socket.as_raw_fd(), request.as_ptr().cast(), request.len(), 0) < 0 {
            return Err(io::Error::last_os_error());
        }
        libc::recv(socket.as_raw_fd(), answer.as_mut_ptr().cast(), answer.len(), 0)
    };
    if size < 20 {
        return Err(io::Error::last_os_error());
    }
    let word = |at: usize| u32::from_ne_bytes([answer[at], answer[at + 1], answer[at + 2], answer[at + 3]]);
    if u16::from_ne_bytes([answer[4], answer[5]]) == libc::NLMSG_ERROR as u16 {
        let code = -(word(16) as i32);
        return if code == libc::ENOENT { Ok(None) } else { Err(io::Error::from_raw_os_error(code)) };
    }
    // The message: 4 bytes, the 48 of the ends, then five numbers, the last of them the inode.
    let inode = if size as usize >= 16 + 72 { word(16 + 68) } else { 0 };
    Ok((inode != 0).then_some(inode.into()))
}

fn udp(from: SocketAddr) -> Option<u64> {
    let read = |name: &str| fs::read_to_string(name).unwrap_or_default();
    let first = if from.is_ipv4() { udp_in(&read("/proc/net/udp"), from) } else { None };
    first.or_else(|| udp_in(&read("/proc/net/udp6"), from))
}

/// The socket of a UDP port: the one with this address, else one that takes every address.
fn udp_in(table: &str, from: SocketAddr) -> Option<u64> {
    let mut any = None;
    for line in table.lines().skip(1) {
        let words: Vec<&str> = line.split_whitespace().collect();
        let (Some((ip, port)), Some(inode)) = (words.get(1).and_then(|own| own.split_once(':')), words.get(9)) else { continue };
        if u16::from_str_radix(port, 16) != Ok(from.port()) {
            continue;
        }
        let inode = inode.parse().ok().filter(|inode| *inode != 0);
        let address = address(ip)?;
        if address == from.ip() || matches!(address, IpAddr::V6(ip) if ip.to_ipv4_mapped().map(IpAddr::V4) == Some(from.ip())) {
            return inode;
        }
        if address.is_unspecified() {
            any = any.or(inode);
        }
    }
    any
}

/// The kernel writes addresses as words in the order of this machine.
fn address(text: &str) -> Option<IpAddr> {
    let mut bytes = Vec::with_capacity(16);
    for at in (0..text.len()).step_by(8) {
        bytes.extend(u32::from_str_radix(text.get(at..at + 8)?, 16).ok()?.to_ne_bytes());
    }
    let four = <[u8; 4]>::try_from(&bytes[..]).ok().map(IpAddr::from);
    four.or_else(|| <[u8; 16]>::try_from(&bytes[..]).ok().map(IpAddr::from))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::{TcpListener, TcpStream, UdpSocket};

    #[test]
    fn finds_this_program_behind_its_sockets() {
        let mut table = Table::default();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let stream = TcpStream::connect(listener.local_addr().unwrap()).unwrap();
        let (from, to) = (stream.local_addr().unwrap(), stream.peer_addr().unwrap());
        let owner = table.owner(TCP, from, to).program().expect("the connection is there");
        assert_eq!((owner.id, owner.own, owner.helper), (std::process::id(), true, true));
        let other = SocketAddr::new(to.ip(), to.port() ^ 1);
        assert!(matches!(table.owner(TCP, from, other), Found::Nobody));

        for any in ["127.0.0.1:0", "0.0.0.0:0", "[::]:0"] {
            let socket = UdpSocket::bind(any).unwrap();
            let from: SocketAddr = ([127, 0, 0, 1], socket.local_addr().unwrap().port()).into();
            let owner = table.owner(17, from, to).program().unwrap_or_else(|| panic!("{any} is there"));
            assert_eq!(owner.id, std::process::id());
            assert!(table.still(from, owner.id));
            drop(socket);
            assert!(!table.still(from, owner.id));
        }
    }

    #[test]
    fn reads_the_name_of_an_app_from_its_group() {
        let names = |unit: &str| desktop_names(&format!("0::/user.slice/user-1000.slice/user@1000.service/app.slice/{unit}\n"));
        assert_eq!(names("app-hiddify@a2aa1419d8f747a9.service"), ["app:hiddify"]);
        assert_eq!(names("app-flatpak-org.mozilla.firefox-3711.scope"), ["app:flatpak-org.mozilla.firefox", "app:org.mozilla.firefox"]);
        assert_eq!(names(r"app-gnome-google\x2dchrome-99.scope"), ["app:gnome-google-chrome", "app:google-chrome"]);
        assert!(names("plasma-plasmashell.service").is_empty());
        assert!(desktop_names("").is_empty());
    }

    #[test]
    fn reads_addresses_of_the_tables() {
        assert_eq!(address("0100007F"), Some("127.0.0.1".parse().unwrap()));
        assert_eq!(address("00000000000000000000000001000000"), Some("::1".parse().unwrap()));
        assert_eq!(address("xyz"), None);
    }
}
