pub mod check;
pub mod control;
pub mod door;
pub mod names;
pub mod nets;
pub mod packet;
#[cfg(windows)]
pub mod plan;
pub mod probe;
pub mod protocol;
pub mod relay;
pub mod resolve;
pub mod run;
#[cfg(windows)]
pub mod selftest;
#[cfg(windows)]
pub mod win;
#[cfg(target_os = "linux")]
pub mod linux;

/// The system this helper is built for.
#[cfg(target_os = "linux")]
pub use linux as system;
#[cfg(windows)]
pub use win as system;

pub fn random() -> u64 {
    use std::hash::{BuildHasher, Hasher};
    std::collections::hash_map::RandomState::new().build_hasher().finish()
}