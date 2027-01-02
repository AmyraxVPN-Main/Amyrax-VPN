package main

import "syscall"

func (u *underlay) bindSocket(fd uintptr) error {
	if u.index == 0 {
		return errNoAdapter
	}
	address, err := syscall.Getsockname(int(fd))
	if err != nil {
		return err
	}
	if _, ipv6 := address.(*syscall.SockaddrInet6); ipv6 {
		return syscall.SetsockoptInt(int(fd), syscall.IPPROTO_IPV6, syscall.IPV6_BOUND_IF, int(u.index))
	}
	return syscall.SetsockoptInt(int(fd), syscall.IPPROTO_IP, syscall.IP_BOUND_IF, int(u.index))
}
