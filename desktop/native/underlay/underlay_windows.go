package main

import (
	"errors"
	"fmt"
	"math/bits"
	"os"
	"syscall"
	"unsafe"
)

const (
	ipUnicastIf      = 31
	ipv6V6Only       = 27
	soProtocolInfo   = 0x2005
	protocolInfoSize = 628
	familyOffset     = 76
)

func (u *underlay) bindSocket(fd uintptr) error {
	if u.index == 0 {
		return errNoAdapter
	}
	socket := syscall.Handle(fd)
	var info [protocolInfoSize]byte
	size := int32(len(info))
	if err := syscall.Getsockopt(socket, syscall.SOL_SOCKET, soProtocolInfo, &info[0], &size); err != nil {
		return os.NewSyscallError("getsockopt SO_PROTOCOL_INFO", err)
	}
	family := *(*int32)(unsafe.Pointer(&info[familyOffset]))

	bind4 := func() error {
		return os.NewSyscallError("setsockopt IP_UNICAST_IF",
			syscall.SetsockoptInt(socket, syscall.IPPROTO_IP, ipUnicastIf, int(int32(swap(u.index)))))
	}
	switch family {
	case syscall.AF_INET:
		if !u.ip4.IsValid() {
			return errors.New("the network adapter has no IPv4 address")
		}
		return bind4()
	case syscall.AF_INET6:
		only6, err := syscall.GetsockoptInt(socket, syscall.IPPROTO_IPV6, ipv6V6Only)
		if err != nil {
			return os.NewSyscallError("getsockopt IPV6_V6ONLY", err)
		}
		if only6&0xff != 0 && !u.ip6.IsValid() {
			return errors.New("the network adapter has no IPv6 address")
		}
		if err := syscall.SetsockoptInt(socket, syscall.IPPROTO_IPV6, ipUnicastIf, int(u.index)); err != nil {
			return os.NewSyscallError("setsockopt IPV6_UNICAST_IF", err)
		}
		if only6&0xff != 0 {
			return nil
		}
		return bind4()
	}
	return fmt.Errorf("socket of address family %d", family)
}

func swap(index uint32) uint32 { return bits.ReverseBytes32(index) }
