package main

import (
	"net"
	"net/netip"
	"unsafe"

	"golang.org/x/sys/windows"
)

func dnsServers(address string) []string {
	ip := net.ParseIP(address)
	if ip == nil {
		return nil
	}
	const flags = windows.GAA_FLAG_SKIP_ANYCAST | windows.GAA_FLAG_SKIP_MULTICAST
	size := uint32(16 * 1024)
	var buffer []byte
	for {
		buffer = make([]byte, size)
		err := windows.GetAdaptersAddresses(
			windows.AF_UNSPEC, flags, 0,
			(*windows.IpAdapterAddresses)(unsafe.Pointer(&buffer[0])), &size)
		if err == nil {
			break
		}
		if err != windows.ERROR_BUFFER_OVERFLOW || size <= uint32(len(buffer)) {
			return nil
		}
	}
	for adapter := (*windows.IpAdapterAddresses)(unsafe.Pointer(&buffer[0])); adapter != nil; adapter = adapter.Next {
		found := false
		for unicast := adapter.FirstUnicastAddress; unicast != nil; unicast = unicast.Next {
			found = found || unicast.Address.IP().Equal(ip)
		}
		if !found {
			continue
		}
		var servers []string
		for server := adapter.FirstDnsServerAddress; server != nil; server = server.Next {
			if parsed, ok := netip.AddrFromSlice(server.Address.IP()); ok && usableDNS(parsed.Unmap()) {
				servers = append(servers, parsed.Unmap().String())
			}
		}
		return servers
	}
	return nil
}

var siteLocal = netip.MustParsePrefix("fec0::/10")

func usableDNS(address netip.Addr) bool {
	return !address.IsUnspecified() && !address.IsMulticast() && !address.IsLinkLocalUnicast() &&
		!siteLocal.Contains(address)
}
