package netsafe

import (
	"context"
	"errors"
	"net"
	"net/netip"
	"testing"
	"time"

	"golang.org/x/net/dns/dnsmessage"
)

func TestDevelopmentTunnelURL(t *testing.T) {
	const host = "index.example.invalid"
	resolver := stubDNS(t, "198.18.2.91", "2001:2::259")
	for _, tc := range []struct {
		name      string
		dev       bool
		allowHost string
		url       string
		wantOK    bool
	}{
		{"approved origin", true, host, "https://" + host + "/v1", true},
		{"explicit HTTPS port", true, host, "https://" + host + ":443/v1", true},
		{"production guard", false, host, "https://" + host, false},
		{"default development guard", true, "", "https://" + host, false},
		{"other host", true, host, "https://other.example.invalid", false},
		{"suffixed host", true, host, "https://" + host + ".other.invalid", false},
		{"other port", true, host, "https://" + host + ":8443", false},
		{"plain HTTP", true, host, "http://" + host + ":443", false},
		{"literal tunnel IP", true, host, "https://198.18.2.91", false},
	} {
		t.Run(tc.name, func(t *testing.T) {
			g := Guard{Dev: tc.dev, Resolver: resolver, DevelopmentTunnelHost: tc.allowHost}
			got, err := g.ValidateURL(context.Background(), tc.url)
			if (err == nil) != tc.wantOK || tc.wantOK && got != tc.url {
				t.Fatalf("ValidateURL(%q) = %q, %v; want success: %t", tc.url, got, err, tc.wantOK)
			}
		})
	}
}

func TestDevelopmentTunnelRetainsAddressChecks(t *testing.T) {
	const host = "index.example.invalid"
	for _, ip := range []string{"127.0.0.1", "192.168.1.2", "169.254.169.254", "fe80::1"} {
		t.Run(ip, func(t *testing.T) {
			g := Guard{Dev: true, Resolver: stubDNS(t, "198.18.2.91", ip), DevelopmentTunnelHost: host}
			if _, err := g.ValidateURL(context.Background(), "https://"+host); err == nil {
				t.Fatalf("ValidateURL accepted a DNS result containing %s", ip)
			}
		})
	}

	g := Guard{Resolver: stubDNS(t, "2001:2::259")}
	if _, err := g.CheckHost(context.Background(), host); !errors.Is(err, ErrBlocked) {
		t.Fatalf("CheckHost on benchmark IPv6 address: %v; want ErrBlocked", err)
	}
}

func TestDevelopmentTunnelDialRequiresExactHostAndPort(t *testing.T) {
	const host = "index.example.invalid"
	g := Guard{Dev: true, Resolver: stubDNS(t, "198.18.2.91"), DevelopmentTunnelHost: host}
	dial := g.DialContext(&net.Dialer{Timeout: time.Second})
	for _, address := range []string{host + ":8443", host + ".other.invalid:443", "other.example.invalid:443"} {
		// An invalid network prevents a connection if the destination check regresses.
		if _, err := dial(context.Background(), "invalid-network", address); !errors.Is(err, ErrBlocked) {
			t.Errorf("DialContext(%q) = %v; want ErrBlocked", address, err)
		}
	}
}

func stubDNS(t *testing.T, addresses ...string) *net.Resolver {
	t.Helper()
	ips := make([]netip.Addr, len(addresses))
	for i, address := range addresses {
		ips[i] = netip.MustParseAddr(address)
	}
	socket, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = socket.Close() })
	go func() {
		buffer := make([]byte, 4096)
		for {
			n, client, err := socket.ReadFrom(buffer)
			if err != nil {
				return
			}
			var request dnsmessage.Message
			if err := request.Unpack(buffer[:n]); err != nil {
				continue
			}
			reply := dnsmessage.Message{
				Header:    dnsmessage.Header{ID: request.ID, Response: true, RecursionAvailable: true},
				Questions: request.Questions,
			}
			for _, question := range request.Questions {
				for _, ip := range ips {
					header := dnsmessage.ResourceHeader{Name: question.Name, Type: question.Type, Class: dnsmessage.ClassINET, TTL: 1}
					switch {
					case question.Type == dnsmessage.TypeA && ip.Is4():
						reply.Answers = append(reply.Answers, dnsmessage.Resource{Header: header, Body: &dnsmessage.AResource{A: ip.As4()}})
					case question.Type == dnsmessage.TypeAAAA && ip.Is6():
						reply.Answers = append(reply.Answers, dnsmessage.Resource{Header: header, Body: &dnsmessage.AAAAResource{AAAA: ip.As16()}})
					}
				}
			}
			response, err := reply.Pack()
			if err == nil {
				_, _ = socket.WriteTo(response, client)
			}
		}
	}()
	return &net.Resolver{
		PreferGo: true,
		Dial: func(ctx context.Context, _, _ string) (net.Conn, error) {
			return (&net.Dialer{}).DialContext(ctx, "udp4", socket.LocalAddr().String())
		},
	}
}
