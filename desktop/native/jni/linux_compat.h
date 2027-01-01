#pragma once

#include <jni.h>

// The Android header takes JNIEnv** here, the one of the desktop Java void**.
#define AttachCurrentThread(env, args) AttachCurrentThread(reinterpret_cast<void**>(env), args)
