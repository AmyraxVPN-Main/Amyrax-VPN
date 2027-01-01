//! The words of the program that only Windows has.

use std::path::PathBuf;

use amyrax_tunnel::win::process::is_administrator;
use amyrax_tunnel::win::tunnel::{Log, Workshop};
use amyrax_tunnel::win::wintun::Wintun;
use amyrax_tunnel::{plan, run, selftest};

fn dll() -> PathBuf {
    std::env::current_exe().unwrap_or_default().with_file_name("wintun.dll")
}

pub fn workshop(log: Log) -> Workshop {
    Workshop { dll: dll(), log }
}

pub fn special(words: &[&str]) -> Option<i32> {
    Some(match *words {
        ["run", app, _] if app.parse::<u32>().is_ok() && !is_administrator() => run::NOT_ADMINISTRATOR as i32,
        ["plan"] => plan::plan(&dll()),
        ["remove-driver"] => match Wintun::load(&dll()).and_then(|wintun| wintun.delete_driver()) {
            Ok(()) => 0,
            Err(failure) => {
                println!("{} ({})", failure.text, failure.code);
                1
            }
        },
        ["selftest", ref rest @ ..] => selftest::ask(rest.first().copied(), rest.contains(&"quiet")),
        ["selftest-elevated", asker, pipe] if is_administrator() => asker.parse().map_or(run::USAGE as i32, |asker| selftest::work(asker, pipe)),
        ["selftest-app", door] if is_administrator() => door.parse().map_or(run::USAGE as i32, selftest::app),
        _ => return None,
    })
}
