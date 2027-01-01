// libamyrax-bind.so: loaded before Tor and OpenVPN, whose programs stay as their makers built them. Every connection
// and datagram to a public address leaves through the real adapter; the ways on this computer are left alone.
#define _GNU_SOURCE
#include "app_linux.h"
#include "underlay_linux.h"
#include <dlfcn.h>
#include <sys/uio.h>

#define REAL(name) static __typeof__(name) *real; if (!real) real = (__typeof__(name) *)dlsym(RTLD_NEXT, #name)

int connect(int fd, const struct sockaddr *to, socklen_t size)
{
    REAL(connect);
    return tie_to_adapter(fd, to) ? -1 : real(fd, to, size);
}

ssize_t sendto(int fd, const void *data, size_t length, int flags, const struct sockaddr *to, socklen_t size)
{
    REAL(sendto);
    return tie_to_adapter(fd, to) ? -1 : real(fd, data, length, flags, to, size);
}

ssize_t sendmsg(int fd, const struct msghdr *message, int flags)
{
    REAL(sendmsg);
    return tie_to_adapter(fd, message->msg_name) ? -1 : real(fd, message, flags);
}

int sendmmsg(int fd, struct mmsghdr *messages, unsigned int count, int flags)
{
    REAL(sendmmsg);
    if (count && tie_to_adapter(fd, messages[0].msg_hdr.msg_name)) {
        return -1;
    }
    return real(fd, messages, count, flags);
}
