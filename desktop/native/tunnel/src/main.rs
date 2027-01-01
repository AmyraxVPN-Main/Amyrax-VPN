use std::time::Duration;

use amyrax_tunnel::system::tunnel::Workshop;
use amyrax_tunnel::{check, run};

#[cfg(windows)]
mod windows;

/// What only this system has, `None` for words that are for every system.
#[cfg(windows)]
use windows::special;

#[cfg(target_os = "linux")]
fn special(words: &[&str]) -> Option<i32> {
    use amyrax_tunnel::linux::adapter;
    Some(match words {
        ["guard", uuid] => adapter::guard(uuid),
        ["plan"] => {
            print!("{}", adapter::describe());
            0
        }
        ["clean-up"] => match adapter::clean_up() {
            Ok(count) => {
                println!("{count} connections removed");
                0
            }
            Err(error) => {
                println!("{error}");
                1
            }
        },
        _ => return None,
    })
}

#[cfg(target_os = "linux")]
fn workshop(log: amyrax_tunnel::system::tunnel::Log) -> Workshop {
    Workshop { log }
}

#[cfg(windows)]
use windows::workshop;

fn main() {
    run::tell_panics();
    let arguments: Vec<String> = std::env::args_os().skip(1).map(|argument| argument.to_string_lossy().into_owned()).collect();
    let words: Vec<&str> = arguments.iter().map(String::as_str).collect();
    let code = special(&words).unwrap_or_else(|| match words[..] {
        ["run", app, pipe] => app.parse().map_or(run::USAGE as i32, |app| run::run(app, pipe, run::LIFE, workshop) as i32),
        ["check", index, ref rest @ ..] => {
            let seconds = rest.first().map_or(Some(6), |seconds| seconds.parse().ok()).filter(|seconds| (1..=30).contains(seconds));
            match (index.parse(), seconds) {
                (Ok(index), Some(seconds)) => check::check(index, Duration::from_secs(seconds)),
                _ => run::USAGE as i32,
            }
        }
        _ => {
            eprintln!("tunnel {}: run | check | plan, see PROTOCOL.md", env!("CARGO_PKG_VERSION"));
            run::USAGE as i32
        }
    });
    std::process::exit(code);
}
