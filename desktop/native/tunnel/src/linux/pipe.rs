//! The way to the app: standard input and output of the process it has started. Nobody else can come in.

use std::io;
use std::os::fd::RawFd;
use std::time::{Duration, Instant};

use crate::protocol::MAX_LINE;

const NAME: &str = "-";

#[derive(Clone)]
pub struct Pipe;

pub struct Lines {
    held: Vec<u8>,
}

pub fn is_name(name: &str) -> bool {
    name == NAME
}

fn wait(fd: RawFd, events: i16, limit: Option<Duration>) -> io::Result<()> {
    let mut one = libc::pollfd { fd, events, revents: 0 };
    let end = limit.map(|limit| Instant::now() + limit);
    loop {
        let left = end.map_or(-1, |end| end.saturating_duration_since(Instant::now()).as_millis() as i32);
        // SAFETY: the pointer is to one live entry.
        match unsafe { libc::poll(&mut one, 1, left) } {
            0 => return Err(io::ErrorKind::TimedOut.into()),
            1.. => return Ok(()),
            _ if io::Error::last_os_error().kind() == io::ErrorKind::Interrupted => {}
            _ => return Err(io::Error::last_os_error()),
        }
    }
}

impl Pipe {
    pub fn open(_name: &str) -> io::Result<Pipe> {
        // SAFETY: plain calls on a descriptor of this process.
        unsafe {
            let flags = libc::fcntl(libc::STDOUT_FILENO, libc::F_GETFL);
            if flags < 0 || libc::fcntl(libc::STDOUT_FILENO, libc::F_SETFL, flags | libc::O_NONBLOCK) < 0 {
                return Err(io::Error::last_os_error());
            }
        }
        Ok(Pipe)
    }

    /// The process on the other side: the one that has started this one.
    pub fn server(&self) -> Option<u32> {
        // SAFETY: takes no arguments and cannot fail.
        Some(unsafe { libc::getppid() } as u32)
    }

    pub fn write(&self, data: &[u8], limit: Duration) -> io::Result<()> {
        let mut rest = data;
        while !rest.is_empty() {
            // SAFETY: the slice is alive during the call.
            let count = unsafe { libc::write(libc::STDOUT_FILENO, rest.as_ptr().cast(), rest.len()) };
            if count >= 0 {
                rest = &rest[count as usize..];
                continue;
            }
            let error = io::Error::last_os_error();
            match error.kind() {
                io::ErrorKind::Interrupted => {}
                io::ErrorKind::WouldBlock => wait(libc::STDOUT_FILENO, libc::POLLOUT, Some(limit))?,
                _ => return Err(error),
            }
        }
        Ok(())
    }

    pub fn lines(&self) -> Lines {
        Lines { held: Vec::new() }
    }
}

impl Lines {
    pub fn next_line(&mut self) -> Option<String> {
        let mut searched = 0;
        loop {
            if let Some(end) = self.held[searched..].iter().position(|&byte| byte == b'\n') {
                let line: Vec<u8> = self.held.drain(..searched + end + 1).collect();
                return Some(String::from_utf8_lossy(&line).trim_end().to_owned());
            }
            searched = self.held.len();
            if searched > MAX_LINE {
                return None;
            }
            let mut buffer = [0; 16_384];
            // SAFETY: the buffer is alive during the call.
            match unsafe { libc::read(libc::STDIN_FILENO, buffer.as_mut_ptr().cast(), buffer.len()) } {
                count if count > 0 => self.held.extend(&buffer[..count as usize]),
                0 => return None,
                _ => match io::Error::last_os_error().kind() {
                    io::ErrorKind::Interrupted => {}
                    io::ErrorKind::WouldBlock => wait(libc::STDIN_FILENO, libc::POLLIN, None).ok()?,
                    _ => return None,
                },
            }
        }
    }
}
