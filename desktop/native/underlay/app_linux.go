package main

import (
	"os"
	"strconv"
	"syscall"
	"time"
	"unsafe"
)

const pidfdOpen = 434

// An engine is of no use without the app. AMYRAX_APP is the number of its process; this program ends when that one is
// gone, also when it was killed and could not tell anybody.
func init() {
	if app, err := strconv.Atoi(os.Getenv("AMYRAX_APP")); err == nil && app > 1 {
		go func() {
			waitForEnd(app)
			os.Exit(0)
		}()
	}
}

func waitForEnd(process int) {
	file, _, problem := syscall.Syscall(pidfdOpen, uintptr(process), 0, 0)
	if problem == 0 {
		poll := struct {
			file           int32
			events, result int16
		}{file: int32(file), events: 1}
		for {
			if count, _, problem := syscall.Syscall(syscall.SYS_POLL, uintptr(unsafe.Pointer(&poll)), 1, ^uintptr(0)); problem == 0 && count == 1 {
				return
			} else if problem != 0 && problem != syscall.EINTR {
				break
			}
		}
	}
	for syscall.Kill(process, 0) != syscall.ESRCH {
		time.Sleep(2 * time.Second)
	}
}
