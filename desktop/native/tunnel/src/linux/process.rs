use std::io;
use std::os::fd::{AsRawFd, FromRawFd, OwnedFd};

/// Another process, held so that its number cannot be given to a new one meanwhile.
pub struct Process(OwnedFd);

impl Process {
    pub fn open(id: u32) -> io::Result<Process> {
        // SAFETY: a plain call; the descriptor it returns is new and owned from here on.
        unsafe {
            let fd = libc::syscall(libc::SYS_pidfd_open, id as libc::pid_t, 0);
            if fd < 0 { Err(io::Error::last_os_error()) } else { Ok(Process(OwnedFd::from_raw_fd(fd as i32))) }
        }
    }

    fn poll(&self, limit: i32) -> bool {
        let mut one = libc::pollfd { fd: self.0.as_raw_fd(), events: libc::POLLIN, revents: 0 };
        // SAFETY: the pointer is to one live entry.
        unsafe { libc::poll(&mut one, 1, limit) > 0 }
    }

    pub fn wait(&self) {
        while !self.poll(-1) {}
    }

    pub fn has_ended(&self) -> bool {
        self.poll(0)
    }
}

/// Keeps the polite requests to end for `when_asked_to_end`. Has to run before the first thread starts.
pub fn hold_signals() {
    // SAFETY: the set is a live local.
    unsafe {
        let set = ending();
        libc::pthread_sigmask(libc::SIG_BLOCK, &set, std::ptr::null_mut());
    }
}

/// Programs started from here should take those requests as usual.
pub fn free_signals() {
    // SAFETY: as above.
    unsafe {
        let set = ending();
        libc::pthread_sigmask(libc::SIG_UNBLOCK, &set, std::ptr::null_mut());
    }
}

unsafe fn ending() -> libc::sigset_t {
    let mut set: libc::sigset_t = std::mem::zeroed();
    libc::sigemptyset(&mut set);
    for signal in [libc::SIGTERM, libc::SIGINT, libc::SIGHUP] {
        libc::sigaddset(&mut set, signal);
    }
    set
}

pub fn when_asked_to_end(then: impl FnOnce() + Send + 'static) {
    std::thread::spawn(move || {
        let mut signal = 0;
        // SAFETY: both pointers are to live locals.
        while unsafe { libc::sigwait(&ending(), &mut signal) } != 0 {}
        then();
    });
}

pub fn end_now(code: u32) -> ! {
    // SAFETY: ends the process at once.
    unsafe { libc::_exit(code as i32) }
}
