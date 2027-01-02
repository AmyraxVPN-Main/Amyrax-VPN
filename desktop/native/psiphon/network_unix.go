//go:build linux || darwin

package main

import (
	"bufio"
	"net/netip"
	"os"
	"strings"
)

// dnsServers is asked only when the program is not tied to an adapter. systemd-resolved keeps the real servers in a
// file of its own, /etc/resolv.conf then names only its stub.
func dnsServers(_ string) []string {
	for _, name := range []string{"/run/systemd/resolve/resolv.conf", "/etc/resolv.conf"} {
		if servers := serversIn(name); len(servers) > 0 {
			return servers
		}
	}
	return nil
}

func serversIn(name string) []string {
	file, err := os.Open(name)
	if err != nil {
		return nil
	}
	defer file.Close()
	var servers []string
	for lines := bufio.NewScanner(file); lines.Scan(); {
		words := strings.Fields(lines.Text())
		if len(words) < 2 || words[0] != "nameserver" {
			continue
		}
		address, err := netip.ParseAddr(words[1])
		if err == nil && !address.IsLoopback() && !address.IsUnspecified() && !address.IsLinkLocalUnicast() {
			servers = append(servers, address.String())
		}
	}
	return servers
}
