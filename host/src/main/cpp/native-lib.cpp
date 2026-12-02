#include <jni.h>
#include <cstdlib>
#include <cstring>
#include <cstdint>
#include <pthread.h>
#include <unistd.h>
#include <android/log.h>
#include "node.h"

// Node can be started only once per process, so each Node run lives in its own Android process.
static int pipe_out[2], pipe_err[2];

static void* pump(void* arg) {
    int fd = (int)(intptr_t)arg;
    int prio = (fd == pipe_err[0]) ? ANDROID_LOG_ERROR : ANDROID_LOG_INFO;
    char buf[2048];
    ssize_t n;
    while ((n = read(fd, buf, sizeof(buf) - 1)) > 0) {
        buf[n] = 0;
        __android_log_write(prio, "MEIYO-NODE", buf);
    }
    return nullptr;
}

static void redirect_output() {
    setvbuf(stdout, nullptr, _IONBF, 0);
    setvbuf(stderr, nullptr, _IONBF, 0);
    pipe(pipe_out); dup2(pipe_out[1], STDOUT_FILENO);
    pipe(pipe_err); dup2(pipe_err[1], STDERR_FILENO);
    pthread_t t;
    pthread_create(&t, nullptr, pump, (void*)(intptr_t)pipe_out[0]); pthread_detach(t);
    pthread_create(&t, nullptr, pump, (void*)(intptr_t)pipe_err[0]); pthread_detach(t);
}

extern "C" JNIEXPORT jint JNICALL
Java_site_meiyo_host_NodeNative_startNode(JNIEnv* env, jobject, jobjectArray arguments) {
    jsize argc = env->GetArrayLength(arguments);
    size_t total = 0;
    for (jsize i = 0; i < argc; i++) {
        jstring s = (jstring)env->GetObjectArrayElement(arguments, i);
        const char* c = env->GetStringUTFChars(s, nullptr);
        total += strlen(c) + 1;
        env->ReleaseStringUTFChars(s, c);
    }
    char* buf = (char*)calloc(total, 1);
    char** argv = (char**)malloc(sizeof(char*) * (argc + 1));
    char* cur = buf;
    for (jsize i = 0; i < argc; i++) {
        jstring s = (jstring)env->GetObjectArrayElement(arguments, i);
        const char* c = env->GetStringUTFChars(s, nullptr);
        size_t len = strlen(c);
        memcpy(cur, c, len);
        argv[i] = cur;
        cur += len + 1;
        env->ReleaseStringUTFChars(s, c);
    }
    argv[argc] = nullptr;
    redirect_output();
    return (jint)node::Start((int)argc, argv);
}
