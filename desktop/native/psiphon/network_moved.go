package main

import "net"

// networkMoved tells a real change of network from a second one that merely showed up. The route to the internet
// also points elsewhere once our own tunnel, or any other adapter, comes up. The connections under way still run
// over the first network then, and dropping them would give the user a new server and with it a new address in the
// middle of a video.
func networkMoved(current, now string, stillOurs func(address string) bool) bool {
	if now == current {
		return false
	}
	return current == "" || !stillOurs(current)
}

// stillOurs tells whether an adapter that is up still has the address.
func stillOurs(address string) bool {
	wanted := net.ParseIP(address)
	adapters, err := net.Interfaces()
	if wanted == nil || err != nil {
		return false
	}
	for _, adapter := range adapters {
		if adapter.Flags&net.FlagUp == 0 {
			continue
		}
		addresses, err := adapter.Addrs()
		if err != nil {
			continue
		}
		for _, held := range addresses {
			if own, ok := held.(*net.IPNet); ok && own.IP.Equal(wanted) {
				return true
			}
		}
	}
	return false
}
