#define _GNU_SOURCE
#include "app_linux.h"
#include "underlay_linux.h"

int underlay_bind(int fd, const struct sockaddr *dst)
{
    return tie_to_adapter(fd, dst);
}
