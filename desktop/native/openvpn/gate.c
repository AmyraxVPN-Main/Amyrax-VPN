// amyrax-gate: stands where OpenVPN expects the program behind its "afunix" tun type (--dev-node unix:<this file>).
// It hands OpenVPN's end of the packet socket to the app, through the socket file named in AMYRAX_GATE, and stays
// connected as long as OpenVPN lives, so the app notices the end. It never sees a packet.
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/prctl.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>

int main(void)
{
    const char *path = getenv("AMYRAX_GATE"), *packets = getenv("TUNTAP_SOCKET_FD");
    const char *address = getenv("ifconfig_local"), *mtu = getenv("tun_mtu");
    struct sockaddr_un door = { .sun_family = AF_UNIX };
    if (!path || !packets || !address || strlen(path) >= sizeof(door.sun_path)) {
        fputs("amyrax-gate: only OpenVPN starts this program\n", stderr);
        return 2;
    }
    prctl(PR_SET_PDEATHSIG, SIGKILL);
    strcpy(door.sun_path, path);
    int app = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0), fd = atoi(packets);
    if (app < 0 || connect(app, (struct sockaddr *)&door, sizeof(door))) {
        perror("amyrax-gate: the app does not answer");
        return 3;
    }
    char hello[128];
    struct iovec part = { hello, (size_t)snprintf(hello, sizeof(hello), "IFCONFIG %s %s\n", address, mtu ? mtu : "1500") };
    union { char room[CMSG_SPACE(sizeof(int))]; struct cmsghdr align; } control = { { 0 } };
    struct msghdr message = { .msg_iov = &part, .msg_iovlen = 1, .msg_control = &control, .msg_controllen = sizeof(control) };
    struct cmsghdr *head = CMSG_FIRSTHDR(&message);
    head->cmsg_level = SOL_SOCKET;
    head->cmsg_type = SCM_RIGHTS;
    head->cmsg_len = CMSG_LEN(sizeof(int));
    memcpy(CMSG_DATA(head), &fd, sizeof(fd));
    if (sendmsg(app, &message, 0) != (ssize_t)part.iov_len) {
        perror("amyrax-gate");
        return 4;
    }
    close(fd);
    char rest;
    return read(app, &rest, 1) < 0; // until the app or OpenVPN goes
}
