package main

import (
	"net"
	"net/netip"
	"strings"
	"sync"
	"time"

	"github.com/Psiphon-Labs/psiphon-tunnel-core/MobileLibrary/psi"
	"github.com/Psiphon-Labs/psiphon-tunnel-core/psiphon/common/networkid"
)

const networkPollInterval = 2 * time.Second

type provider struct {
	out     *output
	exiting *once

	waitingMutex sync.Mutex
	waiting      bool
}

func (p *provider) Notice(noticeJSON string) {
	p.out.line(noticeJSON)
	if strings.Contains(noticeJSON, `"noticeType":"Exiting"`) {
		p.exiting.signal()
	}
}

func (p *provider) HasNetworkConnectivity() int {
	online := localAddress() != ""
	p.waitingMutex.Lock()
	changed := p.waiting == online
	p.waiting = !online
	p.waitingMutex.Unlock()
	if changed && online {
		p.out.line("@online")
	} else if changed {
		p.out.line("@waiting")
	}
	if online {
		return 1
	}
	return 0
}

func (p *provider) GetNetworkID() string {
	adapter := ""
	if bound != nil {
		found, err := net.InterfaceByIndex(int(bound.index))
		if err != nil {
			return "UNKNOWN"
		}
		adapter = found.Name
	}
	id, err := networkid.Get(adapter)
	if err != nil {
		return "UNKNOWN"
	}
	return id
}

func (p *provider) IPv6Synthesize(IPv4Addr string) string { return IPv4Addr }

func (p *provider) HasIPv6Route() int {
	if bound != nil && bound.ip6.IsValid() {
		return 1
	}
	return 0
}

func (p *provider) BindToDevice(fileDescriptor int) (string, error) {
	return "adapter", bound.bindSocket(uintptr(fileDescriptor))
}

func (p *provider) OnAccessToken(_ string) {} // EnableDSLAccessTokenRegistration is not used

func (p *provider) GetDNSServersAsString() string {
	if bound == nil {
		return strings.Join(dnsServers(localAddress()), ",")
	}
	var servers []string
	for _, server := range bound.servers {
		if !server.Addr().IsLoopback() {
			servers = append(servers, server.Addr().String())
		}
	}
	return strings.Join(servers, ",")
}

func (p *provider) watchNetwork(done <-chan struct{}) {
	current := localAddress()
	previous := current
	ticker := time.NewTicker(networkPollInterval)
	defer ticker.Stop()
	for {
		select {
		case <-done:
			return
		case <-ticker.C:
		}
		address := localAddress()
		if address == previous && networkMoved(current, address, stillOurs) {
			current = address
			if address == "" {
				p.out.line("@info NetworkMonitor: clear current active network")
			} else {
				p.out.line("@info NetworkMonitor: set current active network")
			}
			psi.NetworkChanged()
		}
		previous = address
	}
}

func localAddress() string {
	if bound != nil {
		return bound.presentAddress()
	}
	for _, target := range []string{"8.8.8.8:53", "[2001:4860:4860::8888]:53"} {
		conn, err := net.Dial("udp", target)
		if err != nil {
			continue
		}
		address, ok := conn.LocalAddr().(*net.UDPAddr)
		conn.Close()
		if ok && address.IP.IsGlobalUnicast() {
			return address.IP.String()
		}
	}
	return ""
}

func (u *underlay) presentAddress() string {
	adapter, err := net.InterfaceByIndex(int(u.index))
	if err != nil {
		return ""
	}
	addresses, err := adapter.Addrs()
	if err != nil {
		return ""
	}
	for _, own := range []netip.Addr{u.ip4, u.ip6} {
		for _, address := range addresses {
			if prefix, err := netip.ParsePrefix(address.String()); own.IsValid() && err == nil && prefix.Addr().Unmap() == own {
				return own.String()
			}
		}
	}
	return ""
}
