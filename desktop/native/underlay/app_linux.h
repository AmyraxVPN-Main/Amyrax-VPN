// An engine is of no use without the app. AMYRAX_APP is the number of its process; this program ends when that one is
// gone, also when it was killed and could not tell anybody.
#pragma once
#include <errno.h>
#include <poll.h>
#include <pthread.h>
#include <signal.h>
#include <stdint.h>
#include <stdlib.h>
#include <sys/syscall.h>
#include <unistd.h>

static void *wait_for_app(void *number)
{
    int app = (int)(intptr_t)number;
    struct pollfd wait = { (int)syscall(434 /* pidfd_open */, app, 0), POLLIN, 0 };
    while (wait.fd >= 0) {
        int count = poll(&wait, 1, -1);
        if (count == 1) {
            _exit(0);
        }
        if (count < 0 && errno != EINTR) {
            break;
        }
    }
    while (!kill(app, 0) || errno != ESRCH) {
        sleep(2);
    }
    _exit(0);
}

__attribute__((constructor)) static void end_with_app(void)
{
    const char *text = getenv("AMYRAX_APP");
    int app = text ? atoi(text) : 0;
    if (app <= 1) {
        return;
    }
    // Signals are for the threads of the program itself.
    sigset_t all, before;
    sigfillset(&all);
    pthread_sigmask(SIG_SETMASK, &all, &before);
    pthread_t thread;
    if (!pthread_create(&thread, NULL, wait_for_app, (void *)(intptr_t)app)) {
        pthread_detach(thread);
    }
    pthread_sigmask(SIG_SETMASK, &before, NULL);
}
