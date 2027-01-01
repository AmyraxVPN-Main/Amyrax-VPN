package main

import (
	"errors"
	"os"
	"syscall"
)

const (
	soDomain        = 39
	soBindToIfindex = 62
)

// bindSocket ties a socket to the real adapter. No rights are needed as long as the socket is not tied yet
// (Linux 5.7), and the routes of the tunnel do not apply to it any more: they lead to another adapter.
func (u *underlay) bindSocket(fd uintptr) error {
	if u.index == 0 {
		return errNoAdapter
	}
	socket := int(fd)
	if now, err := syscall.GetsockoptInt(socket, syscall.SOL_SOCKET, soBindToIfindex); err == nil && now == int(u.index) {
		return nil
	}
	family, err := syscall.GetsockoptInt(socket, syscall.SOL_SOCKET, soDomain)
	if err != nil {
		return os.NewSyscallError("getsockopt SO_DOMAIN", err)
	}
	only6 := 0
	if family == syscall.AF_INET6 {
		only6, _ = syscall.GetsockoptInt(socket, syscall.IPPROTO_IPV6, syscall.IPV6_V6ONLY)
	}
	if family == syscall.AF_INET && !u.ip4.IsValid() {
		return errors.New("the network adapter has no IPv4 address")
	}
	if only6 != 0 && !u.ip6.IsValid() {
		return errors.New("the network adapter has no IPv6 address")
	}
	return os.NewSyscallError("setsockopt SO_BINDTOIFINDEX",
		syscall.SetsockoptInt(socket, syscall.SOL_SOCKET, soBindToIfindex, int(u.index)))
}
