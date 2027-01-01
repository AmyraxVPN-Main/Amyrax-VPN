//! The network as the kernel shows it: adapters, their addresses, the way out, the servers for names.

use std::collections::BTreeMap;
use std::ffi::{CStr, CString};
use std::io;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr, UdpSocket};
use std::os::fd::AsRawFd;
use std::process::{Command, Stdio};

use crate::nets::Net;

/// Every adapter with its addresses, in the order of the kernel.
pub fn addresses() -> io::Result<BTreeMap<String, Vec<(IpAddr, u8)>>> {
    let mut found: BTreeMap<String, Vec<(IpAddr, u8)>> = BTreeMap::new();
    // SAFETY: the list is walked while it is alive and freed once.
    unsafe {
        let mut list = std::ptr::null_mut();
        if libc::getifaddrs(&mut list) != 0 {
            return Err(io::Error::last_os_error());
        }
        let mut at = list;
        while let Some(entry) = at.as_ref() {
            let name = CStr::from_ptr(entry.ifa_name).to_string_lossy().into_owned();
            let ips = found.entry(name).or_default();
            if let Some(ip) = ip_of(entry.ifa_addr) {
                let bits = match ip_of(entry.ifa_netmask) {
                    Some(IpAddr::V4(mask)) => u32::from(mask).count_ones(),
                    Some(IpAddr::V6(mask)) => u128::from(mask).count_ones(),
                    None => if ip.is_ipv4() { 32 } else { 128 },
                };
                ips.push((ip, bits as u8));
            }
            at = entry.ifa_next;
        }
        libc::freeifaddrs(list);
    }
    Ok(found)
}

unsafe fn ip_of(address: *const libc::sockaddr) -> Option<IpAddr> {
    match i32::from(address.as_ref()?.sa_family) {
        libc::AF_INET => Some(Ipv4Addr::from((*address.cast::<libc::sockaddr_in>()).sin_addr.s_addr.to_ne_bytes()).into()),
        libc::AF_INET6 => Some(Ipv6Addr::from((*address.cast::<libc::sockaddr_in6>()).sin6_addr.s6_addr).into()),
        _ => None,
    }
}

/// Asked from the kernel and not read in /sys, which can show the network of another namespace.
pub fn index_of(name: &str) -> Option<u32> {
    let name = CString::new(name).ok()?;
    // SAFETY: the name ends with a zero and is alive during the call.
    Some(unsafe { libc::if_nametoindex(name.as_ptr()) }).filter(|index| *index != 0)
}

pub fn exists(name: &str) -> bool {
    index_of(name).is_some()
}

pub fn mtu_of(name: &str) -> Option<usize> {
    let socket = UdpSocket::bind((Ipv4Addr::LOCALHOST, 0)).ok()?;
    // SAFETY: the request is a live local; the longest name still leaves a zero at the end.
    unsafe {
        let mut request: libc::ifreq = std::mem::zeroed();
        for (room, sign) in request.ifr_name.iter_mut().zip(name.bytes().take(libc::IFNAMSIZ - 1)) {
            *room = sign as libc::c_char;
        }
        let done = libc::ioctl(socket.as_raw_fd(), libc::SIOCGIFMTU, &raw mut request);
        (done == 0).then_some(request.ifr_ifru.ifru_mtu as usize)
    }
}

/// The routes of the main table: adapter, network, metric.
fn main_routes() -> Vec<(String, Net, u32)> {
    let text = std::fs::read_to_string("/proc/net/route").unwrap_or_default();
    text.lines().skip(1).filter_map(route).collect()
}

fn route(line: &str) -> Option<(String, Net, u32)> {
    let words: Vec<&str> = line.split_whitespace().collect();
    let number = |at: usize| u32::from_str_radix(words.get(at)?, 16).ok();
    let is_up = number(3)? & 1 == 1;
    let net = Net::new(Ipv4Addr::from(number(1)?.to_ne_bytes()).into(), number(7)?.count_ones() as u8);
    is_up.then_some((words[0].to_owned(), net, words.get(6)?.parse().ok()?))
}

/// Networks an address of ours must not fall into.
pub fn used_networks() -> io::Result<Vec<Net>> {
    let own = addresses()?.into_values().flatten().filter(|(ip, _)| ip.is_ipv4()).map(|(ip, len)| Net::new(ip, len));
    let routes = main_routes().into_iter().map(|(_, net, _)| net);
    Ok(own.chain(routes).filter(|net| net.len >= 8 && !crate::nets::is_multicast(net.ip)).collect())
}

/// The adapter that leads to the internet when the tunnel is not there.
pub fn way_out(ours: &str) -> Option<(String, u32)> {
    let defaults = main_routes().into_iter().filter(|(name, net, _)| net.len == 0 && name != ours);
    let (name, ..) = defaults.min_by_key(|(_, _, metric)| *metric)?;
    let index = index_of(&name)?;
    Some((name, index))
}

/// Which adapter a packet to this address would take now, with every rule and table in force.
pub fn best_route(to: IpAddr) -> Result<u32, u32> {
    let code = |error: io::Error| error.raw_os_error().unwrap_or(0) as u32;
    let any: IpAddr = if to.is_ipv4() { Ipv4Addr::UNSPECIFIED.into() } else { Ipv6Addr::UNSPECIFIED.into() };
    let socket = UdpSocket::bind((any, 0)).map_err(code)?;
    socket.connect(SocketAddr::new(to, 9)).map_err(code)?;
    let from = socket.local_addr().map_err(code)?.ip();
    let all = addresses().map_err(code)?;
    all.iter().find(|(_, ips)| ips.iter().any(|(ip, _)| *ip == from)).and_then(|(name, _)| index_of(name)).ok_or(0)
}

pub fn has_ip6() -> bool {
    std::fs::read_to_string("/proc/sys/net/ipv6/conf/all/disable_ipv6").is_ok_and(|text| text.trim() == "0")
}

/// The DNS servers the real adapter was given, IPv4 only.
pub fn servers_of(adapter: &str) -> Vec<Ipv4Addr> {
    let lists = [("nmcli", vec!["-g", "IP4.DNS", "device", "show", adapter]), ("resolvectl", vec!["dns", adapter])];
    for (program, arguments) in lists {
        let text = run(program, &arguments).unwrap_or_default();
        let found: Vec<Ipv4Addr> = text.split([' ', '\n', '|', ',']).filter_map(|word| word.trim().parse().ok()).collect();
        if !found.is_empty() {
            return found.into_iter().filter(|ip| !ip.is_loopback() && !ip.is_unspecified()).collect();
        }
    }
    let text = std::fs::read_to_string("/etc/resolv.conf").unwrap_or_default();
    let servers = text.lines().filter_map(|line| line.strip_prefix("nameserver")?.trim().parse::<Ipv4Addr>().ok());
    servers.filter(|ip| !ip.is_loopback()).collect()
}

/// Runs a tool of the system and gives what it printed, or what it complained about.
pub fn run(program: &str, arguments: &[&str]) -> Result<String, String> {
    let mut command = Command::new(program);
    command.args(arguments).env("LC_ALL", "C").stdin(Stdio::null());
    // SAFETY: only calls that are allowed between fork and exec.
    unsafe {
        std::os::unix::process::CommandExt::pre_exec(&mut command, || {
            super::process::free_signals();
            Ok(())
        });
    }
    let done = command.output().map_err(|error| format!("{program}: {error}"))?;
    if done.status.success() {
        return Ok(String::from_utf8_lossy(&done.stdout).into_owned());
    }
    let complaint = String::from_utf8_lossy(&done.stderr);
    Err(format!("{program} {}: {}", arguments.iter().take(3).copied().collect::<Vec<_>>().join(" "), complaint.trim().chars().take(300).collect::<String>()))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_a_line_of_the_route_table() {
        let line = "wlan0\t00000000\t01FAA60A\t0003\t0\t0\t600\t00000000\t0\t0\t0";
        assert_eq!(route(line), Some(("wlan0".into(), "0.0.0.0/0".parse().unwrap(), 600)));
        let line = "wlan0\t00FAA60A\t00000000\t0001\t0\t0\t600\t00FFFFFF\t0\t0\t0";
        assert_eq!(route(line), Some(("wlan0".into(), "10.166.250.0/24".parse().unwrap(), 600)));
        assert_eq!(route("wlan0\t00FAA60A\t00000000\t0000\t0\t0\t600\t00FFFFFF\t0\t0\t0"), None);
        assert_eq!(route("words"), None);
    }

    #[test]
    fn knows_this_computer() {
        let all = addresses().unwrap();
        assert!(all["lo"].contains(&(Ipv4Addr::LOCALHOST.into(), 8)));
        assert_eq!(best_route(Ipv4Addr::LOCALHOST.into()).ok(), index_of("lo"));
        assert_eq!(mtu_of("lo"), Some(65_536));
        assert!(!exists("no-such-one"));
    }
}
