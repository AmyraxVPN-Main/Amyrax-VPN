package main

import "testing"

func TestNetworkMoved(t *testing.T) {
	held := func(addresses ...string) func(string) bool {
		return func(address string) bool {
			for _, own := range addresses {
				if own == address {
					return true
				}
			}
			return false
		}
	}
	cases := []struct {
		name         string
		current, now string
		held         func(string) bool
		moved        bool
	}{
		{"nothing happened", "192.168.1.5", "192.168.1.5", held("192.168.1.5"), false},
		{"our own tunnel came up", "192.168.1.5", "198.18.77.1", held("192.168.1.5", "198.18.77.1"), false},
		{"wifi gave way to a phone", "192.168.1.5", "192.168.43.7", held("192.168.43.7"), true},
		{"the network went away", "192.168.1.5", "", held(), true},
		{"the network came back", "", "192.168.1.5", held("192.168.1.5"), true},
	}
	for _, c := range cases {
		if got := networkMoved(c.current, c.now, c.held); got != c.moved {
			t.Errorf("%s: moved=%v, want %v", c.name, got, c.moved)
		}
	}
	if !stillOurs("127.0.0.1") || stillOurs("203.0.113.9") || stillOurs("") {
		t.Error("stillOurs does not know this computer's own addresses")
	}
}
