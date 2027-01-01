// Ties a socket to the real network adapter below the tunnel, as AMYRAX_BIND_INDEX, _IP4 and _IP6 say.
// No rights are needed as long as the socket is not tied yet (Linux 5.7).
#pragma once
#include <arpa/inet.h>
#include <errno.h>
#include <netinet/in.h>
#include <stdlib.h>
#include <sys/socket.h>

#ifndef SO_BINDTOIFINDEX
#define SO_BINDTOIFINDEX 62
#endif

// The addresses that the routes of the tunnel leave out.
static int is_local4(const unsigned char *a)
{
    return a[0] == 127 || a[0] == 10 || (a[0] == 172 && (a[1] & 0xf0) == 16)
        || (a[0] == 192 && a[1] == 168) || (a[0] == 169 && a[1] == 254) || (a[0] | a[1] | a[2] | a[3]) == 0;
}

static int is_local6(const struct in6_addr *a)
{
    return IN6_IS_ADDR_LOOPBACK(a) || IN6_IS_ADDR_UNSPECIFIED(a) || IN6_IS_ADDR_LINKLOCAL(a)
        || (a->s6_addr[0] & 0xfe) == 0xfc;
}

// 0: the socket may go on. -1 with errno: there is no way below the tunnel.
static int tie_to_adapter(int fd, const struct sockaddr *to)
{
    const char *text = getenv("AMYRAX_BIND_INDEX");
    if (!text || !to) {
        return 0;
    }
    const unsigned char *ip4 = NULL;
    if (to->sa_family == AF_INET) {
        ip4 = (const unsigned char *)&((const struct sockaddr_in *)to)->sin_addr;
    } else if (to->sa_family == AF_INET6) {
        const struct in6_addr *ip6 = &((const struct sockaddr_in6 *)to)->sin6_addr;
        if (IN6_IS_ADDR_V4MAPPED(ip6)) {
            ip4 = ip6->s6_addr + 12;
        } else if (is_local6(ip6)) {
            return 0;
        }
    } else {
        return 0;
    }
    if (ip4 && is_local4(ip4)) {
        return 0;
    }
    // strtol of a new C library would not be there on an older system.
    int index = 0, now = 0, digits = 0;
    while (text[digits] >= '0' && text[digits] <= '9' && digits < 9) {
        index = index * 10 + text[digits++] - '0';
    }
    const char *own = getenv(ip4 ? "AMYRAX_BIND_IP4" : "AMYRAX_BIND_IP6");
    if (text[digits] || index <= 0 || !own || !*own) {
        errno = ENETUNREACH;
        return -1;
    }
    socklen_t size = sizeof(now);
    if (!getsockopt(fd, SOL_SOCKET, SO_BINDTOIFINDEX, &now, &size) && now == index) {
        return 0;
    }
    return setsockopt(fd, SOL_SOCKET, SO_BINDTOIFINDEX, &index, sizeof(index));
}
