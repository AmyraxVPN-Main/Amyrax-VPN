/* New C libraries give strtol and its relatives a new name that older systems do not have. This keeps the old one, so that
   the programs also start on a system with an older library than the computer they were built on. */
#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif
#include <features.h>
#undef __GLIBC_USE_C2X_STRTOL
#define __GLIBC_USE_C2X_STRTOL 0
#undef __GLIBC_USE_C23_STRTOL
#define __GLIBC_USE_C23_STRTOL 0
