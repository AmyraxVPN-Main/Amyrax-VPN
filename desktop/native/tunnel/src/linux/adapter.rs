//! The adapter of the tunnel with its addresses, routes, rules and DNS server.
//!
//! NetworkManager does the work for the user who sits at the computer, without a password: it makes an adapter that
//! belongs to them, and removes everything together when the connection is deleted. The routes live in a table of
//! their own. Two rules lead there: first the usual table without its way to the internet (so the home network stays
//! reachable), then ours. Sockets that are tied to the real adapter find nothing in our table and go on as before.

use std::fmt::Write;
use std::io;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};
use std::process::{Child, Command, Stdio};
use std::time::{Duration, Instant};

use super::{net, tun};
use crate::nets::Net;
use crate::protocol::{Failure, ADAPTER_NAME};

pub const IP6: Ipv6Addr = Ipv6Addr::new(0xfdfe, 0xdcba, 0x9876, 0, 0, 0, 0, 1);
const TITLE: &str = "Amyrax VPN";
const TABLE: &str = "47120";
const RULES: [u32; 3] = [20110, 20111, 20112];
/// The test laboratory has no NetworkManager, but the right to do everything in its own network.
const BY_HAND: &str = "AMYRAX_TUNNEL_BY_HAND";

pub struct Plan {
    pub ip4: (Ipv4Addr, u8),
    pub dns4: Ipv4Addr,
    pub ip6: bool,
    pub routes: Vec<Net>,
}

impl Plan {
    fn list(&self, v4: bool) -> Vec<String> {
        self.routes.iter().filter(|net| net.is_v4() == v4).map(Net::to_string).collect()
    }
}

enum Hands {
    Manager { uuid: String, _guard: Option<Child> },
    Own { resolv: Option<(String, String)> },
}

pub struct Adapter {
    hands: Hands,
    plan: Plan,
    from: Vec<IpAddr>,
}

fn failed(step: &'static str) -> impl Fn(String) -> Failure {
    move |text| Failure::new(step, 0, text)
}

fn nmcli(arguments: &[&str]) -> Result<String, String> {
    net::run("nmcli", arguments)
}

/// Whether NetworkManager does this without asking for a password. Asking the user again and again is worse than
/// saying that it does not work.
pub fn is_allowed() -> Result<(), String> {
    let text = nmcli(&["-t", "-f", "PERMISSION,VALUE", "general", "permissions"])?;
    for wanted in ["network-control", "settings.modify.own"] {
        let line = text.lines().find_map(|line| line.strip_prefix("org.freedesktop.NetworkManager.")?.strip_prefix(wanted)?.strip_prefix(':'));
        if line != Some("yes") {
            return Err(format!("NetworkManager does not let this user do it ({wanted}: {})", line.unwrap_or("?")));
        }
    }
    Ok(())
}

/// What a killed helper has left. Adapters of others are not touched, even with our name.
pub fn clean_up() -> Result<usize, String> {
    let all = nmcli(&["-t", "-f", "UUID,TYPE,NAME", "connection", "show"])?;
    let ours: Vec<&str> = all.lines().filter_map(|line| line.strip_suffix(&format!(":tun:{TITLE}"))).collect();
    for uuid in &ours {
        nmcli(&["-w", "8", "connection", "delete", "uuid", uuid])?;
    }
    Ok(ours.len())
}

/// Runs as a process of its own: waits until the helper is gone in whatever way, then removes the connection.
pub fn guard(uuid: &str) -> i32 {
    let _ = io::copy(&mut io::stdin(), &mut io::sink());
    let there = nmcli(&["-t", "-f", "UUID", "connection", "show"]).is_ok_and(|all| all.lines().any(|line| line == uuid));
    if there { i32::from(nmcli(&["-w", "8", "connection", "delete", "uuid", uuid]).is_err()) } else { 0 }
}

fn start_guard(uuid: &str) -> io::Result<Child> {
    let mut command = Command::new(std::env::current_exe()?);
    command.args(["guard", uuid]).stdin(Stdio::piped()).stdout(Stdio::null()).stderr(Stdio::null());
    // SAFETY: only calls that are allowed between fork and exec.
    unsafe {
        std::os::unix::process::CommandExt::pre_exec(&mut command, || {
            libc::setsid();
            Ok(())
        });
    }
    command.spawn()
}

/// The adapter counts as unplugged until somebody has opened it, and NetworkManager waits two seconds for the plug. So it
/// is opened as soon as it is there, while NetworkManager is still at work.
fn bring_up(uuid: &str) -> Result<tun::Session, String> {
    let mut session = None;
    std::thread::scope(|scope| {
        let up = scope.spawn(|| nmcli(&["-w", "10", "connection", "up", "uuid", uuid]));
        while !up.is_finished() {
            if session.is_none() && net::exists(ADAPTER_NAME) {
                session = tun::open(ADAPTER_NAME).ok();
            }
            std::thread::sleep(Duration::from_millis(5));
        }
        up.join().map_err(|_| "NetworkManager could not be asked".to_owned())?
    })?;
    session.map_or_else(|| tun::open(ADAPTER_NAME).map_err(|error| format!("opening the adapter: {error}")), Ok)
}

fn new_uuid() -> Result<String, String> {
    std::fs::read_to_string("/proc/sys/kernel/random/uuid").map(|text| text.trim().to_owned()).map_err(|error| error.to_string())
}

fn wait_for(limit: Duration, ready: impl Fn() -> bool) -> bool {
    let end = Instant::now() + limit;
    while !ready() {
        if Instant::now() >= end {
            return false;
        }
        std::thread::sleep(Duration::from_millis(20));
    }
    true
}

impl Adapter {
    /// The adapter with its addresses and routes. Nothing goes there before `lead`.
    pub fn create(plan: Plan) -> Result<(Adapter, tun::Session), Failure> {
        let by_hand = std::env::var_os(BY_HAND).is_some();
        let (adapter, session) = if by_hand { Adapter::by_hand(plan) } else { Adapter::by_manager(plan) }?;
        let has_address = || net::addresses().is_ok_and(|all| all.get(ADAPTER_NAME).is_some_and(|ips| ips.contains(&(adapter.plan.ip4.0.into(), adapter.plan.ip4.1))));
        if !wait_for(Duration::from_secs(5), has_address) {
            return Err(Failure::new("address", 0, "the adapter has no address"));
        }
        Ok((adapter, session))
    }

    fn by_manager(plan: Plan) -> Result<(Adapter, tun::Session), Failure> {
        let wrong = failed("adapter");
        is_allowed().map_err(&wrong)?;
        clean_up().map_err(&wrong)?;
        if net::exists(ADAPTER_NAME) {
            return Err(wrong(format!("another program has an adapter called {ADAPTER_NAME}")));
        }
        let uuid = new_uuid().map_err(&wrong)?;
        // SAFETY: takes no arguments and cannot fail.
        let user = unsafe { libc::getuid() }.to_string();
        let permission = std::env::var("USER").map(|name| format!("user:{name}")).unwrap_or_default();
        let (own4, own6) = (format!("{}/{}", plan.ip4.0, plan.ip4.1), format!("{IP6}/126"));
        let (routes4, routes6) = (plan.list(true).join(","), plan.list(false).join(","));
        let mut words = vec![
            "connection", "add", "save", "no", "type", "tun", "ifname", ADAPTER_NAME, "con-name", TITLE, "connection.uuid", &uuid,
            "connection.autoconnect", "no", "connection.permissions", &permission,
            "tun.mode", "tun", "tun.owner", &user, "tun.pi", "no", "tun.vnet-hdr", "no",
            "ipv4.method", "manual", "ipv4.addresses", &own4, "ipv4.route-table", TABLE, "ipv4.routes", &routes4,
        ];
        if plan.ip6 {
            words.extend(["ipv6.method", "manual", "ipv6.addresses", &own6, "ipv6.route-table", TABLE, "ipv6.routes", &routes6]);
        } else {
            words.extend(["ipv6.method", "disabled"]);
        }
        nmcli(&words).map_err(&wrong)?;
        let guard = start_guard(&uuid).ok();
        // From here on, dropping it removes the connection again.
        let adapter = Adapter { hands: Hands::Manager { uuid: uuid.clone(), _guard: guard }, plan, from: Vec::new() };
        let session = bring_up(&uuid).map_err(&wrong)?;
        Ok((adapter, session))
    }

    fn by_hand(plan: Plan) -> Result<(Adapter, tun::Session), Failure> {
        let wrong = failed("adapter");
        let session = tun::open(ADAPTER_NAME).map_err(|error| wrong(format!("making the adapter: {error}")))?;
        let adapter = Adapter { hands: Hands::Own { resolv: None }, plan, from: Vec::new() };
        let ip = |words: &str| net::run("ip", &words.split(' ').collect::<Vec<_>>());
        ip(&format!("address add {}/{} dev {ADAPTER_NAME}", adapter.plan.ip4.0, adapter.plan.ip4.1)).map_err(&wrong)?;
        if adapter.plan.ip6 {
            ip(&format!("address add {IP6}/126 dev {ADAPTER_NAME} nodad")).map_err(&wrong)?;
        }
        ip(&format!("link set {ADAPTER_NAME} up")).map_err(&wrong)?;
        for route in &adapter.plan.routes {
            ip(&format!("route add {route} dev {ADAPTER_NAME} table {TABLE}")).map_err(&wrong)?;
        }
        Ok((adapter, session))
    }

    /// Leads the traffic of the computer into the tunnel, or puts the rules and the DNS server right again.
    pub fn lead(&mut self) -> Result<(), Failure> {
        self.from = strict_addresses();
        let families: &[bool] = if self.plan.ip6 { &[true, false] } else { &[true] };
        let rules: Vec<Vec<String>> = families.iter().map(|v4| rules(&self.from, *v4)).collect();
        let wrong = failed("route");
        let dns = self.plan.dns4.to_string();
        match &mut self.hands {
            Hands::Manager { .. } => {
                let mut words = vec!["device".to_owned(), "modify".into(), ADAPTER_NAME.into()];
                for (family, rules) in ["ipv4", "ipv6"].iter().zip(&rules) {
                    let rules: Vec<String> = rules.iter().map(|rule| rule.replace("lookup", "table").replace("table main", "table 254")).collect();
                    words.extend([format!("{family}.routing-rules"), rules.join(", ")]);
                }
                words.extend(["ipv4.dns", &dns, "ipv4.dns-priority", "-1000", "ipv4.dns-search", "~."].map(String::from));
                nmcli(&words.iter().map(String::as_str).collect::<Vec<_>>()).map_err(wrong)?;
            }
            Hands::Own { resolv } => {
                remove_rules();
                for (family, rules) in ["-4", "-6"].iter().zip(&rules) {
                    for rule in rules {
                        let words: Vec<&str> = [*family, "rule", "add"].into_iter().chain(rule.split(' ')).collect();
                        net::run("ip", &words).map_err(&wrong)?;
                    }
                }
                if let (Ok(file), None) = (std::env::var("AMYRAX_LAB_RESOLV"), &resolv) {
                    let before = std::fs::read_to_string(&file).unwrap_or_default();
                    std::fs::write(&file, format!("nameserver {dns}\n")).map_err(|error| Failure::new("dns", 0, error.to_string()))?;
                    *resolv = Some((file, before));
                }
            }
        }
        Ok(())
    }

    /// The addresses of the real network have changed in a way the rules have to follow.
    pub fn is_outdated(&self) -> bool {
        self.from != strict_addresses()
    }
}

/// Where the kernel checks strictly that answers come from where it would send to, connections of the real adapter
/// need a rule that says so. Usually it does not, and then connections from before go into the tunnel as well.
fn strict_addresses() -> Vec<IpAddr> {
    let Some((name, _)) = net::way_out(ADAPTER_NAME) else { return Vec::new() };
    let filter = |of: &str| std::fs::read_to_string(format!("/proc/sys/net/ipv4/conf/{of}/rp_filter")).ok().and_then(|text| text.trim().parse::<u8>().ok()).unwrap_or(0);
    if filter("all").max(filter(&name)) != 1 {
        return Vec::new();
    }
    let mut all = net::addresses().unwrap_or_default().remove(&name).unwrap_or_default();
    all.retain(|(ip, _)| ip.is_ipv4());
    all.sort_unstable();
    all.into_iter().map(|(ip, _)| ip).collect()
}

fn rules(from: &[IpAddr], v4: bool) -> Vec<String> {
    let mut rules: Vec<String> = from.iter().filter(|ip| ip.is_ipv4() == v4).map(|ip| format!("priority {} from {ip} lookup main", RULES[0])).collect();
    rules.push(format!("priority {} lookup main suppress_prefixlength 0", RULES[1]));
    rules.push(format!("priority {} lookup {TABLE}", RULES[2]));
    rules
}

fn remove_rules() {
    for family in ["-4", "-6"] {
        for priority in RULES {
            while net::run("ip", &[family, "rule", "del", "priority", &priority.to_string()]).is_ok() {}
        }
    }
}

impl Drop for Adapter {
    fn drop(&mut self) {
        match &mut self.hands {
            Hands::Manager { uuid, _guard: guard } => {
                let _ = nmcli(&["-w", "8", "connection", "delete", "uuid", uuid]);
                if let Some(guard) = guard {
                    drop(guard.stdin.take());
                    let _ = guard.wait();
                }
            }
            Hands::Own { resolv } => {
                remove_rules();
                if let Some((file, before)) = resolv {
                    let _ = std::fs::write(file, before);
                }
            }
        }
    }
}

/// What `create` and `lead` would do here, for people who look for a fault.
pub fn describe() -> String {
    let mut text = String::new();
    let _ = writeln!(text, "NetworkManager: {}", is_allowed().map_or_else(|error| error, |()| "allowed without a password".into()));
    let _ = writeln!(text, "way out: {:?}", net::way_out(ADAPTER_NAME));
    let _ = writeln!(text, "rules: {:?}", rules(&strict_addresses(), true));
    text
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rules_leave_the_home_network_alone() {
        assert_eq!(rules(&[], true), ["priority 20111 lookup main suppress_prefixlength 0", "priority 20112 lookup 47120"]);
        let from = ["192.168.1.5".parse().unwrap()];
        assert_eq!(rules(&from, true)[0], "priority 20110 from 192.168.1.5 lookup main");
        assert_eq!(rules(&from, false).len(), 2);
    }
}
