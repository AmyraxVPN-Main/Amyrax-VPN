//! What the helper asks of Linux. Nothing here needs root: NetworkManager makes the adapter for the user and gives it
//! to them, and every socket for the real network is tied to its adapter.

pub mod adapter;
pub mod net;
pub mod outside;
pub mod owner;
pub mod pipe;
pub mod process;
pub mod tun;
pub mod tunnel;

/// Time that stands still while the computer sleeps.
pub fn awake_ms() -> u64 {
    let mut time = libc::timespec { tv_sec: 0, tv_nsec: 0 };
    // SAFETY: the pointer is to a live local.
    unsafe { libc::clock_gettime(libc::CLOCK_MONOTONIC, &mut time) };
    time.tv_sec as u64 * 1_000 + time.tv_nsec as u64 / 1_000_000
}

pub fn kernel_version() -> String {
    std::fs::read_to_string("/proc/sys/kernel/osrelease").map_or_else(|_| "?".into(), |text| text.trim().to_owned())
}
