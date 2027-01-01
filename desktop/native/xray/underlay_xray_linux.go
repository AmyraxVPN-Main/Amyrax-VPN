package main

import (
	gonet "net"
	"net/netip"
	"syscall"

	"github.com/xtls/xray-core/transport/internet"
)

// An address as the source is enough on Windows. Here the way of a packet depends on the adapter, so every socket
// that Xray opens for a public destination is tied to it. A datagram socket has its own address by then: the dialer
// gives it one only when the destination is public.
func init() {
	if bound == nil {
		return
	}
	internet.Controllers = append(internet.Controllers, func(network, address string, c syscall.RawConn) error {
		host, _, err := gonet.SplitHostPort(address)
		if err != nil {
			return err
		}
		if ip, err := netip.ParseAddr(host); err != nil || isLocal(ip) && ip.Unmap() != bound.ip4 && ip != bound.ip6 {
			return nil
		}
		return bound.control(network, address, c)
	})
}
