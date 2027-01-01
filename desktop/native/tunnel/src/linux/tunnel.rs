use std::fs::File;
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::os::fd::AsRawFd;
use std::path::PathBuf;
use std::rc::Rc;
use std::sync::mpsc::{channel, Receiver};

use super::adapter::{Adapter, Plan};
use super::outside::RealNetwork;
use super::owner::{Own, Table};
use super::tun::Pump;
use super::{awake_ms, net};
use crate::control::{Builder, Built, Tunnel};
use crate::nets::{self, Net};
use crate::protocol::{Failure, Mode, Policy, Split, Start, ADAPTER_NAME};
use crate::relay::{Bypass, Limits, Notice, Relay, Setup};

pub type Log = Rc<dyn Fn(String)>;

/// Any address that has to go into the tunnel. Nothing is sent there.
const FAR: IpAddr = IpAddr::V4(Ipv4Addr::new(1, 1, 1, 1));

/// Only one tunnel of this app at a time. The lock goes with the process, whatever happens to it.
struct Turn(#[allow(dead_code)] File);

impl Turn {
    fn take() -> Result<Turn, Failure> {
        let folder = std::env::var_os("XDG_RUNTIME_DIR").map_or_else(std::env::temp_dir, PathBuf::from);
        let wrong = |error: std::io::Error| Failure::new("adapter", code_of(&error), format!("the lock of the tunnel: {error}"));
        let file = File::options().create(true).append(true).open(folder.join("amyrax-vpn-tunnel.lock")).map_err(wrong)?;
        for _ in 0..50 {
            // SAFETY: a plain call on a live descriptor.
            if unsafe { libc::flock(file.as_raw_fd(), libc::LOCK_EX | libc::LOCK_NB) } == 0 {
                return Ok(Turn(file));
            }
            std::thread::sleep(std::time::Duration::from_millis(100));
        }
        Err(Failure::new("adapter", libc::EEXIST as u32, "another tunnel of this app is running"))
    }
}

pub struct Workshop {
    pub log: Log,
}

pub struct Real {
    // In the order in which they have to go.
    adapter: Adapter,
    pump: Pump,
    relay: Relay,
    _turn: Turn,
    log: Log,
    own: Table,
    held: bool,
    built: Built,
    door: SocketAddr,
    notices: Receiver<Notice>,
    beat: (u64, u64, u32),
    looked: u64,
    bad: u32,
}

fn door(port: u16) -> SocketAddr {
    SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), port)
}

fn code_of(error: &std::io::Error) -> u32 {
    error.raw_os_error().unwrap_or(0) as u32
}

/// A program as the app names it: the full path of its file, or "app:" and the name of its desktop file.
fn is_program(name: &str) -> bool {
    let is_file = name.len() > 1 && name.starts_with('/') && !name.split('/').any(|part| part == "." || part == "..");
    (is_file || name.strip_prefix("app:").is_some_and(|name| !name.is_empty())) && !name.contains('\0')
}

fn bypass(split: &Split, log: &Log) -> Bypass {
    if split.mode == Mode::All {
        return Bypass::default();
    }
    let apps: Vec<String> = split.apps.iter().filter(|name| is_program(name)).cloned().collect();
    // A name in the menu is often a link to the real file.
    let real = apps.iter().filter_map(|path| Some(std::fs::canonicalize(path).ok()?.to_string_lossy().into_owned()));
    let all: Vec<String> = apps.iter().cloned().chain(real).collect();
    log(format!("split {}: {} programs", split.mode.name(), split.apps.len()));
    Bypass::new(split.mode, all)
}

fn noted<T>(log: &Log, what: &str, result: Result<T, Failure>) -> Result<T, Failure> {
    match &result {
        Ok(_) => log(format!("{what}: ok")),
        Err(failure) => log(format!("{what}: {} ({})", failure.text, failure.code)),
    }
    result
}

fn know_own(own: &Table, paths: &[String], only_own: bool) {
    let paths = paths.iter().filter(|path| is_program(path)).take(64);
    *own.own() = Own { paths: paths.map(|path| path.to_lowercase()).collect(), only_own };
}

impl Builder for Workshop {
    type Tunnel = Real;

    fn build(&mut self, start: &Start) -> Result<Real, Failure> {
        let log = self.log.clone();
        log(format!("amyrax-tunnel {}, Linux {}", env!("CARGO_PKG_VERSION"), super::kernel_version()));
        let turn = noted(&log, "looking for another tunnel", Turn::take())?;
        let used = net::used_networks().map_err(|error| Failure::new("route", code_of(&error), error.to_string()));
        let addresses = nets::choose_addresses(start.ip4, start.dns4, start.fake4, &noted(&log, "reading the routes", used)?)
            .ok_or_else(|| Failure::new("address", 0, "other adapters use all the addresses we could take"))?;
        let ip6 = net::has_ip6();
        let mut routes = start.routes.as_deref().map_or_else(nets::default_routes, nets::tunnel_routes);
        routes.retain(|route| route.is_v4() || ip6);
        log(format!("address {}/{}, {} routes, IPv6 {ip6}", addresses.ip4, addresses.len, routes.len()));
        let plan = Plan { ip4: (addresses.ip4, addresses.len), dns4: addresses.dns4, ip6, routes };
        let (mut adapter, session) = noted(&log, "making the adapter", Adapter::create(plan))?;
        let index = net::index_of(ADAPTER_NAME).ok_or_else(|| Failure::new("adapter", 0, "the adapter is gone"))?;

        let own = Table::default();
        let (tell, notices) = channel();
        let setup = Setup {
            door: door(start.socks),
            policy: start.policy,
            mtu: net::mtu_of(ADAPTER_NAME).unwrap_or(1500),
            dns4: addresses.dns4,
            fake4: addresses.fake4,
            net4: Net::new(addresses.ip4.into(), addresses.len),
            limits: Limits::default(),
            bypass: bypass(&start.split, &log),
        };
        know_own(&own, &start.own, !setup.bypass.is_on());
        let notice = move |what| {
            let _ = tell.send(what);
        };
        let threads = |error: std::io::Error| Failure::new("relay", code_of(&error), error.to_string());
        let relay = Relay::start(setup, Box::new(session.clone()), Box::new(own.clone()), Box::new(RealNetwork::default()), Box::new(notice)).map_err(threads);
        let relay = noted(&log, "starting the relay", relay)?;
        let pump = noted(&log, "starting to read packets", Pump::start(session, relay.inlet()).map_err(threads))?;
        noted(&log, "leading the traffic into the tunnel", adapter.lead())?;

        let built = Built {
            index,
            luid: index.into(),
            ip4: format!("{}/{}", addresses.ip4, addresses.len),
            dns4: addresses.dns4.to_string(),
            fake4: addresses.fake4.to_string(),
            ip6,
        };
        let now = awake_ms();
        let beat = (relay.beat(), now, 0);
        Ok(Real { adapter, pump, relay, _turn: turn, log, own, held: false, built, door: door(start.socks), notices, beat, looked: now, bad: 0 })
    }
}

impl Real {
    fn look(&mut self) -> Result<Option<String>, Failure> {
        if !net::exists(ADAPTER_NAME) {
            return Err(Failure::new("adapter", 0, "the adapter is gone"));
        }
        let leads = net::best_route(FAR) == Ok(self.built.index);
        if leads && !self.adapter.is_outdated() {
            return Ok(None);
        }
        self.adapter.lead()?;
        if net::best_route(FAR) != Ok(self.built.index) {
            return Err(Failure::new("route", 0, "the traffic goes past the tunnel"));
        }
        Ok(Some(if leads { "the network has changed, the rules follow it" } else { "the way into the tunnel was gone and is back" }.into()))
    }
}

impl Tunnel for Real {
    fn built(&self) -> Built {
        self.built.clone()
    }

    fn hold(&mut self) {
        self.held = true;
        self.relay.hold();
    }

    fn flow(&mut self, socks: u16, policy: Policy) {
        self.door = door(socks);
        self.held = false;
        self.relay.hold();
        while self.notices.try_recv().is_ok() {}
        self.relay.reset_stats();
        self.relay.flow(self.door, policy);
    }

    fn set_own(&mut self, own: &[String]) -> Result<(), Failure> {
        let only_own = self.own.own().only_own;
        know_own(&self.own, own, only_own);
        Ok(())
    }

    fn set_split(&mut self, split: &Split) -> Result<(), Failure> {
        let bypass = bypass(split, &self.log);
        self.own.own().only_own = !bypass.is_on();
        self.relay.split(bypass);
        if !self.held {
            self.relay.reset_stats();
        }
        Ok(())
    }

    fn stats(&self) -> ([u64; 4], usize) {
        self.relay.stats()
    }

    fn health(&mut self) -> Result<Vec<String>, Failure> {
        let mut lines = Vec::new();
        while let Ok(notice) = self.notices.try_recv() {
            match notice {
                Notice::Log(line) => lines.push(line),
                Notice::DoorDead => return Err(Failure::new("relay", 0, format!("nobody answers on the SOCKS port {}", self.door.port()))),
            }
        }
        if let Some(code) = self.pump.has_ended() {
            return Err(Failure::new("adapter", code, "the adapter was disabled or removed"));
        }
        let now = awake_ms();
        let beat = self.relay.beat();
        if beat != self.beat.0 {
            self.beat = (beat, now, 0);
        } else if now - self.beat.1 >= 1_000 {
            self.beat = (beat, now, self.beat.2 + 1);
        }
        if self.beat.2 >= 10 {
            (self.log)("the relay hangs, the helper ends itself".into());
            super::process::end_now(crate::run::HUNG);
        }
        if now - self.looked < 2_000 {
            return Ok(lines);
        }
        self.looked = now;
        match self.look() {
            Ok(line) => {
                self.bad = 0;
                lines.extend(line);
            }
            Err(failure) => {
                self.bad += 1;
                if self.bad >= 4 {
                    return Err(failure);
                }
                lines.push(format!("{}: {}, looking again", failure.step, failure.text));
            }
        }
        Ok(lines)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn knows_what_can_be_a_program() {
        for good in ["/usr/bin/firefox", "/opt/My App/app", "app:org.mozilla.firefox"] {
            assert!(is_program(good), "{good}");
        }
        for bad in ["", "/", "firefox", r"C:\a.exe", "/usr/../bin/a", "app:", "/a\0b"] {
            assert!(!is_program(bad), "{bad:?}");
        }
    }
}
