#include <jni.h>
#include <android/log.h>
#include <arpa/inet.h>
#include <errno.h>
#include <getopt.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <unistd.h>

#include "params.h"
#include "hev-main.h"

#define LOG_TAG "GoodTunnelNative"
#ifdef NDEBUG
#define LOGD(...) ((void)0)
#define LOGI(...) ((void)0)
#define LOGW(...) ((void)0)
#define LOGE(...) ((void)0)
#else
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#endif

#define GT_OK 0
#define GT_ERR_INVALID_ARGS -1
#define GT_ERR_ALREADY_RUNNING -2
#define GT_ERR_THREAD_START -3
#define GT_ERR_JNI -4
#define GT_ERR_NO_MEM -5
#define GT_MIN_LISTEN_BACKLOG 128

extern int ciadpi_main(int argc, char **argv);
extern int server_fd;
extern int __real_socket(int domain, int type, int protocol);
extern int __real_listen(int sockfd, int backlog);
extern int __real_setsockopt(int sockfd, int level, int optname, const void *optval, socklen_t optlen);
extern volatile int goodtunnel_drop_quic;
extern volatile int goodtunnel_doh_port;

/* --------------------------------------------------------------------------
 * JNI VM & Thread Attachment State
 * -------------------------------------------------------------------------- */
static JavaVM *g_vm = NULL;
static pthread_key_t g_jni_env_key;
static pthread_once_t g_key_once = PTHREAD_ONCE_INIT;

static void detach_current_thread(void *arg) {
    (void)arg;
    if (g_vm != NULL) {
        (*g_vm)->DetachCurrentThread(g_vm);
    }
}

static void make_jni_env_key(void) {
    pthread_key_create(&g_jni_env_key, detach_current_thread);
}

static JNIEnv *get_jni_env(void) {
    if (g_vm == NULL) {
        return NULL;
    }
    JNIEnv *env = NULL;
    jint status = (*g_vm)->GetEnv(g_vm, (void **)&env, JNI_VERSION_1_6);
    if (status == JNI_OK) {
        return env;
    }
    if (status == JNI_EDETACHED) {
        if ((*g_vm)->AttachCurrentThread(g_vm, &env, NULL) == JNI_OK) {
            pthread_once(&g_key_once, make_jni_env_key);
            pthread_setspecific(g_jni_env_key, env);
            return env;
        }
    }
    return NULL;
}

/* --------------------------------------------------------------------------
 * SocketProtector Callback & Linker Wrappers (--wrap=socket, listen, daemon)
 * -------------------------------------------------------------------------- */
static pthread_mutex_t g_protector_mutex = PTHREAD_MUTEX_INITIALIZER;
static jobject g_protector_obj = NULL;
static jmethodID g_protect_method = NULL;
static atomic_bool g_require_socket_protect = false;
static _Thread_local bool g_is_proxy_thread = false;

static void clear_protector_locked(JNIEnv *env) {
    if (g_protector_obj != NULL && env != NULL) {
        (*env)->DeleteGlobalRef(env, g_protector_obj);
    }
    g_protector_obj = NULL;
    g_protect_method = NULL;
}

static bool invoke_socket_protector(int fd) {
    pthread_mutex_lock(&g_protector_mutex);
    if (g_protector_obj == NULL || g_protect_method == NULL) {
        pthread_mutex_unlock(&g_protector_mutex);
        return false;
    }

    JNIEnv *env = get_jni_env();
    if (env == NULL) {
        pthread_mutex_unlock(&g_protector_mutex);
        return false;
    }

    jobject local_protector = (*env)->NewLocalRef(env, g_protector_obj);
    jmethodID protect_mid = g_protect_method;
    pthread_mutex_unlock(&g_protector_mutex);

    if (local_protector == NULL) {
        return false;
    }

    jboolean protected_ok = (*env)->CallBooleanMethod(env, local_protector, protect_mid, (jint)fd);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        protected_ok = JNI_FALSE;
    }
    (*env)->DeleteLocalRef(env, local_protector);
    return protected_ok == JNI_TRUE;
}

int goodtunnel_protect_fd(int fd) {
    if (fd < 0) {
        return -1;
    }
    if (!atomic_load_explicit(&g_require_socket_protect, memory_order_acquire)) {
        return 0;
    }
    return invoke_socket_protector(fd) ? 0 : -1;
}

int __wrap_socket(int domain, int type, int protocol) {
    int fd = __real_socket(domain, type, protocol);
    if (fd >= 0 && g_is_proxy_thread) {
        int base_type = type & ~(SOCK_NONBLOCK | SOCK_CLOEXEC);
        if (base_type == SOCK_DGRAM && (domain == AF_INET || domain == AF_INET6)) {
#ifdef IP_PMTUDISC_DONT
            int pmtu_opt = IP_PMTUDISC_DONT;
            (void)__real_setsockopt(fd, IPPROTO_IP, IP_MTU_DISCOVER, &pmtu_opt, sizeof(pmtu_opt));
#endif
#ifdef IPV6_PMTUDISC_DONT
            if (domain == AF_INET6) {
                int pmtu6_opt = IPV6_PMTUDISC_DONT;
                (void)__real_setsockopt(fd, IPPROTO_IPV6, IPV6_MTU_DISCOVER, &pmtu6_opt, sizeof(pmtu6_opt));
            }
#endif
        }
        if ((domain == AF_INET || domain == AF_INET6) &&
            atomic_load_explicit(&g_require_socket_protect, memory_order_acquire)) {
            if (!invoke_socket_protector(fd)) {
                LOGW("Socket protect callback failed for fd=%d; closing socket", fd);
                close(fd);
                errno = EACCES;
                return -1;
            }
        }
    }
    return fd;
}

int __wrap_listen(int sockfd, int backlog) {
    int effective_backlog = (backlog < GT_MIN_LISTEN_BACKLOG) ? GT_MIN_LISTEN_BACKLOG : backlog;
    return __real_listen(sockfd, effective_backlog);
}

int __wrap_daemon(int nochdir, int noclose) {
    (void)nochdir;
    (void)noclose;
    errno = EPERM;
    return -1;
}

int __wrap_setsockopt(int sockfd, int level, int optname, const void *optval, socklen_t optlen) {
    if (g_is_proxy_thread &&
        level == IPPROTO_TCP &&
        optname == TCP_SYNCNT &&
        optval != NULL &&
        optlen == sizeof(int)) {
        int val = *(const int *)optval;
        if (val < 3) {
            int clamped = 3;
            return __real_setsockopt(sockfd, level, optname, &clamped, sizeof(clamped));
        }
    }
    return __real_setsockopt(sockfd, level, optname, optval, optlen);
}

/* --------------------------------------------------------------------------
 * byedpi (ciadpi) Lifecycle State
 * -------------------------------------------------------------------------- */
typedef struct {
    int argc;
    char **argv;
} ProxyThreadArgs;

static pthread_mutex_t g_proxy_mutex = PTHREAD_MUTEX_INITIALIZER;
static pthread_t g_proxy_thread;
static bool g_proxy_thread_joinable = false;
static atomic_bool g_proxy_running = false;

static void free_proxy_args(ProxyThreadArgs *ctx) {
    if (ctx == NULL) {
        return;
    }
    if (ctx->argv != NULL) {
        for (int i = 0; i < ctx->argc; i++) {
            free(ctx->argv[i]);
        }
        free(ctx->argv);
    }
    free(ctx);
}

static void reset_byedpi_defaults(void) {
    memset(&params, 0, sizeof(params));
    params.await_int = 10;
    params.ipv6 = 1;
    params.resolve = 1;
    params.udp = 1;
    params.max_open = 2048;
    params.bfsize = 32768;
    params.baddr.in6.sin6_family = AF_INET6;
    params.laddr.in.sin_family = AF_INET;
    params.debug = 0;

    optind = 1;
    opterr = 0;
    optopt = 0;
#if defined(__BIONIC__) || defined(__FreeBSD__) || defined(__APPLE__)
    optreset = 1;
#endif
    __atomic_store_n(&server_fd, -1, __ATOMIC_RELEASE);
}

static void *proxy_thread_main(void *arg) {
    g_is_proxy_thread = true;
    ProxyThreadArgs *ctx = (ProxyThreadArgs *)arg;

    LOGI("ciadpi proxy thread started (argc=%d)", ctx->argc);
    reset_byedpi_defaults();
    int rc = ciadpi_main(ctx->argc, ctx->argv);
    (void)rc;
    LOGI("ciadpi proxy thread exited (rc=%d)", rc);

    free_proxy_args(ctx);

    JNIEnv *env = get_jni_env();
    pthread_mutex_lock(&g_protector_mutex);
    clear_protector_locked(env);
    pthread_mutex_unlock(&g_protector_mutex);

    atomic_store_explicit(&g_require_socket_protect, false, memory_order_release);
    atomic_store_explicit(&g_proxy_running, false, memory_order_release);
    g_is_proxy_thread = false;
    return NULL;
}

/* --------------------------------------------------------------------------
 * hev-socks5-tunnel Lifecycle State
 * -------------------------------------------------------------------------- */
typedef struct {
    int tun_fd;
    char *config_yaml;
    size_t config_len;
} TunnelThreadArgs;

static pthread_mutex_t g_tunnel_mutex = PTHREAD_MUTEX_INITIALIZER;
static pthread_t g_tunnel_thread;
static bool g_tunnel_thread_joinable = false;
static atomic_bool g_tunnel_running = false;

static void *tunnel_thread_main(void *arg) {
    TunnelThreadArgs *ctx = (TunnelThreadArgs *)arg;

    LOGI("hev-socks5-tunnel thread started");
    int rc = hev_socks5_tunnel_main_from_str(
        (const unsigned char *)ctx->config_yaml,
        (unsigned int)ctx->config_len,
        ctx->tun_fd
    );
    (void)rc;
    LOGI("hev-socks5-tunnel thread exited (rc=%d)", rc);

    free(ctx->config_yaml);
    free(ctx);

    atomic_store_explicit(&g_tunnel_running, false, memory_order_release);
    return NULL;
}

/* --------------------------------------------------------------------------
 * JNI Exports
 * -------------------------------------------------------------------------- */
JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)reserved;
    g_vm = vm;
    pthread_once(&g_key_once, make_jni_env_key);
    return JNI_VERSION_1_6;
}

JNIEXPORT jint JNICALL
Java_com_goodtunnel_app_nativebridge_NativeEngineBridge_nativeStartProxy(
    JNIEnv *env,
    jobject thiz,
    jobjectArray args,
    jobject protector,
    jboolean requireSocketProtect
) {
    (void)thiz;
    if (args == NULL) {
        return GT_ERR_INVALID_ARGS;
    }
    if (requireSocketProtect == JNI_TRUE && protector == NULL) {
        return GT_ERR_INVALID_ARGS;
    }

    pthread_mutex_lock(&g_proxy_mutex);
    if (atomic_load_explicit(&g_proxy_running, memory_order_acquire)) {
        pthread_mutex_unlock(&g_proxy_mutex);
        return GT_ERR_ALREADY_RUNNING;
    }
    if (g_proxy_thread_joinable) {
        pthread_join(g_proxy_thread, NULL);
        g_proxy_thread_joinable = false;
    }

    jsize arg_len = (*env)->GetArrayLength(env, args);
    if (arg_len < 0) {
        pthread_mutex_unlock(&g_proxy_mutex);
        return GT_ERR_INVALID_ARGS;
    }

    ProxyThreadArgs *ctx = calloc(1, sizeof(ProxyThreadArgs));
    if (ctx == NULL) {
        pthread_mutex_unlock(&g_proxy_mutex);
        return GT_ERR_NO_MEM;
    }

    ctx->argc = (int)arg_len + 1;
    ctx->argv = calloc((size_t)ctx->argc, sizeof(char *));
    if (ctx->argv == NULL) {
        free(ctx);
        pthread_mutex_unlock(&g_proxy_mutex);
        return GT_ERR_NO_MEM;
    }

    ctx->argv[0] = strdup("ciadpi");
    if (ctx->argv[0] == NULL) {
        free_proxy_args(ctx);
        pthread_mutex_unlock(&g_proxy_mutex);
        return GT_ERR_NO_MEM;
    }

    for (jsize i = 0; i < arg_len; i++) {
        jstring jarg = (jstring)(*env)->GetObjectArrayElement(env, args, i);
        if (jarg == NULL) {
            free_proxy_args(ctx);
            pthread_mutex_unlock(&g_proxy_mutex);
            return GT_ERR_INVALID_ARGS;
        }
        const char *utf = (*env)->GetStringUTFChars(env, jarg, NULL);
        if (utf == NULL) {
            (*env)->DeleteLocalRef(env, jarg);
            free_proxy_args(ctx);
            pthread_mutex_unlock(&g_proxy_mutex);
            return GT_ERR_JNI;
        }
        ctx->argv[i + 1] = strdup(utf);
        (*env)->ReleaseStringUTFChars(env, jarg, utf);
        (*env)->DeleteLocalRef(env, jarg);
        if (ctx->argv[i + 1] == NULL) {
            free_proxy_args(ctx);
            pthread_mutex_unlock(&g_proxy_mutex);
            return GT_ERR_NO_MEM;
        }
    }

    jobject global_protector = NULL;
    jmethodID protect_mid = NULL;
    if (requireSocketProtect == JNI_TRUE && protector != NULL) {
        jclass protector_cls = (*env)->GetObjectClass(env, protector);
        if (protector_cls == NULL) {
            free_proxy_args(ctx);
            pthread_mutex_unlock(&g_proxy_mutex);
            return GT_ERR_JNI;
        }
        protect_mid = (*env)->GetMethodID(env, protector_cls, "protect", "(I)Z");
        (*env)->DeleteLocalRef(env, protector_cls);
        if (protect_mid == NULL) {
            if ((*env)->ExceptionCheck(env)) {
                (*env)->ExceptionClear(env);
            }
            free_proxy_args(ctx);
            pthread_mutex_unlock(&g_proxy_mutex);
            return GT_ERR_JNI;
        }

        global_protector = (*env)->NewGlobalRef(env, protector);
        if (global_protector == NULL) {
            free_proxy_args(ctx);
            pthread_mutex_unlock(&g_proxy_mutex);
            return GT_ERR_JNI;
        }
    }

    pthread_mutex_lock(&g_protector_mutex);
    clear_protector_locked(env);
    g_protector_obj = global_protector;
    g_protect_method = protect_mid;
    pthread_mutex_unlock(&g_protector_mutex);

    atomic_store_explicit(
        &g_require_socket_protect,
        requireSocketProtect == JNI_TRUE,
        memory_order_release
    );
    atomic_store_explicit(&g_proxy_running, true, memory_order_release);

    if (pthread_create(&g_proxy_thread, NULL, proxy_thread_main, ctx) != 0) {
        atomic_store_explicit(&g_proxy_running, false, memory_order_release);
        atomic_store_explicit(&g_require_socket_protect, false, memory_order_release);
        pthread_mutex_lock(&g_protector_mutex);
        clear_protector_locked(env);
        pthread_mutex_unlock(&g_protector_mutex);
        free_proxy_args(ctx);
        pthread_mutex_unlock(&g_proxy_mutex);
        return GT_ERR_THREAD_START;
    }

    g_proxy_thread_joinable = true;
    pthread_mutex_unlock(&g_proxy_mutex);
    return GT_OK;
}

JNIEXPORT void JNICALL
Java_com_goodtunnel_app_nativebridge_NativeEngineBridge_nativeStopProxy(
    JNIEnv *env,
    jobject thiz
) {
    (void)thiz;
    pthread_mutex_lock(&g_proxy_mutex);
    if (!g_proxy_thread_joinable) {
        pthread_mutex_unlock(&g_proxy_mutex);
        return;
    }

    for (int attempt = 0; attempt < 50; attempt++) {
        int sfd = __atomic_load_n(&server_fd, __ATOMIC_ACQUIRE);
        if (sfd >= 0) {
            shutdown(sfd, SHUT_RDWR);
            break;
        }
        if (!atomic_load_explicit(&g_proxy_running, memory_order_acquire)) {
            break;
        }
        usleep(10000);
    }

    pthread_t thread_to_join = g_proxy_thread;
    g_proxy_thread_joinable = false;
    pthread_mutex_unlock(&g_proxy_mutex);

    pthread_join(thread_to_join, NULL);

    pthread_mutex_lock(&g_proxy_mutex);
    if (!atomic_load_explicit(&g_proxy_running, memory_order_acquire)) {
        atomic_store_explicit(&g_require_socket_protect, false, memory_order_release);
        pthread_mutex_lock(&g_protector_mutex);
        clear_protector_locked(env);
        pthread_mutex_unlock(&g_protector_mutex);
    }
    pthread_mutex_unlock(&g_proxy_mutex);

    LOGI("ciadpi proxy stopped");
}

static bool is_valid_socks_host(const char *host) {
    if (host == NULL || host[0] == '\0') {
        return false;
    }
    for (const char *p = host; *p != '\0'; p++) {
        char c = *p;
        bool allowed = (c >= 'A' && c <= 'Z') ||
                       (c >= 'a' && c <= 'z') ||
                       (c >= '0' && c <= '9') ||
                       c == '.' || c == ':' || c == '-';
        if (!allowed) {
            return false;
        }
    }
    return true;
}

JNIEXPORT jint JNICALL
Java_com_goodtunnel_app_nativebridge_NativeEngineBridge_nativeStartTunnel(
    JNIEnv *env,
    jobject thiz,
    jint tunFd,
    jstring socksHost,
    jint socksPort,
    jstring udpMode,
    jint mtu
) {
    (void)thiz;
    if (tunFd < 0 || socksHost == NULL || udpMode == NULL ||
        socksPort <= 0 || socksPort > 65535 || mtu <= 0) {
        return GT_ERR_INVALID_ARGS;
    }

    pthread_mutex_lock(&g_tunnel_mutex);
    if (atomic_load_explicit(&g_tunnel_running, memory_order_acquire)) {
        pthread_mutex_unlock(&g_tunnel_mutex);
        return GT_ERR_ALREADY_RUNNING;
    }
    if (g_tunnel_thread_joinable) {
        pthread_join(g_tunnel_thread, NULL);
        g_tunnel_thread_joinable = false;
    }

    const char *host_utf = (*env)->GetStringUTFChars(env, socksHost, NULL);
    const char *udp_utf = (*env)->GetStringUTFChars(env, udpMode, NULL);
    if (host_utf == NULL || udp_utf == NULL) {
        if (host_utf != NULL) (*env)->ReleaseStringUTFChars(env, socksHost, host_utf);
        if (udp_utf != NULL) (*env)->ReleaseStringUTFChars(env, udpMode, udp_utf);
        pthread_mutex_unlock(&g_tunnel_mutex);
        return GT_ERR_JNI;
    }

    if (!is_valid_socks_host(host_utf)) {
        (*env)->ReleaseStringUTFChars(env, socksHost, host_utf);
        (*env)->ReleaseStringUTFChars(env, udpMode, udp_utf);
        pthread_mutex_unlock(&g_tunnel_mutex);
        return GT_ERR_INVALID_ARGS;
    }

    const char *safe_udp = (strcmp(udp_utf, "tcp") == 0) ? "tcp" : "udp";
    char yaml_buf[768];
    int yaml_len = snprintf(
        yaml_buf,
        sizeof(yaml_buf),
        "tunnel:\n"
        "  mtu: %d\n"
        "socks5:\n"
        "  port: %d\n"
        "  address: '%s'\n"
        "  udp: '%s'\n"
        "misc:\n"
        "  task-stack-size: 81920\n"
        "  tcp-buffer-size: 65536\n"
        "  udp-recv-buffer-size: 524288\n"
        "  connect-timeout: 10000\n"
        "  tcp-read-write-timeout: 300000\n"
        "  udp-read-write-timeout: 60000\n"
        "  limit-nofile: 65535\n"
        "  log-level: warn\n",
        (int)mtu,
        (int)socksPort,
        host_utf,
        safe_udp
    );

    (*env)->ReleaseStringUTFChars(env, socksHost, host_utf);
    (*env)->ReleaseStringUTFChars(env, udpMode, udp_utf);

    if (yaml_len <= 0 || (size_t)yaml_len >= sizeof(yaml_buf)) {
        pthread_mutex_unlock(&g_tunnel_mutex);
        return GT_ERR_INVALID_ARGS;
    }

    TunnelThreadArgs *ctx = calloc(1, sizeof(TunnelThreadArgs));
    if (ctx == NULL) {
        pthread_mutex_unlock(&g_tunnel_mutex);
        return GT_ERR_NO_MEM;
    }
    ctx->tun_fd = (int)tunFd;
    ctx->config_len = (size_t)yaml_len;
    ctx->config_yaml = malloc(ctx->config_len + 1);
    if (ctx->config_yaml == NULL) {
        free(ctx);
        pthread_mutex_unlock(&g_tunnel_mutex);
        return GT_ERR_NO_MEM;
    }
    memcpy(ctx->config_yaml, yaml_buf, ctx->config_len + 1);

    atomic_store_explicit(&g_tunnel_running, true, memory_order_release);
    if (pthread_create(&g_tunnel_thread, NULL, tunnel_thread_main, ctx) != 0) {
        atomic_store_explicit(&g_tunnel_running, false, memory_order_release);
        free(ctx->config_yaml);
        free(ctx);
        pthread_mutex_unlock(&g_tunnel_mutex);
        return GT_ERR_THREAD_START;
    }

    g_tunnel_thread_joinable = true;
    pthread_mutex_unlock(&g_tunnel_mutex);
    return GT_OK;
}

JNIEXPORT void JNICALL
Java_com_goodtunnel_app_nativebridge_NativeEngineBridge_nativeStopTunnel(
    JNIEnv *env,
    jobject thiz
) {
    (void)env;
    (void)thiz;
    pthread_mutex_lock(&g_tunnel_mutex);
    if (!g_tunnel_thread_joinable) {
        pthread_mutex_unlock(&g_tunnel_mutex);
        return;
    }

    hev_socks5_tunnel_quit();
    pthread_t thread_to_join = g_tunnel_thread;
    g_tunnel_thread_joinable = false;
    pthread_mutex_unlock(&g_tunnel_mutex);

    pthread_join(thread_to_join, NULL);

    pthread_mutex_lock(&g_tunnel_mutex);
    if (!atomic_load_explicit(&g_tunnel_running, memory_order_acquire)) {
        LOGI("hev-socks5-tunnel stopped");
    }
    pthread_mutex_unlock(&g_tunnel_mutex);
}

JNIEXPORT jlongArray JNICALL
Java_com_goodtunnel_app_nativebridge_NativeEngineBridge_nativeGetTunnelStats(
    JNIEnv *env,
    jobject thiz
) {
    (void)thiz;
    jlong stats[4] = {0, 0, 0, 0};

    if (atomic_load_explicit(&g_tunnel_running, memory_order_acquire)) {
        size_t tx_packets = 0;
        size_t tx_bytes = 0;
        size_t rx_packets = 0;
        size_t rx_bytes = 0;
        hev_socks5_tunnel_stats(&tx_packets, &tx_bytes, &rx_packets, &rx_bytes);
        stats[0] = (jlong)tx_packets;
        stats[1] = (jlong)tx_bytes;
        stats[2] = (jlong)rx_packets;
        stats[3] = (jlong)rx_bytes;
    }

    jlongArray result = (*env)->NewLongArray(env, 4);
    if (result == NULL) {
        return NULL;
    }
    (*env)->SetLongArrayRegion(env, result, 0, 4, stats);
    return result;
}

JNIEXPORT void JNICALL
Java_com_goodtunnel_app_nativebridge_NativeEngineBridge_nativeSetDropQuic(
    JNIEnv *env,
    jobject thiz,
    jboolean enabled
) {
    (void)env;
    (void)thiz;
    __atomic_store_n(&goodtunnel_drop_quic, enabled ? 1 : 0, __ATOMIC_RELEASE);
}

JNIEXPORT void JNICALL
Java_com_goodtunnel_app_nativebridge_NativeEngineBridge_nativeSetDohPort(
    JNIEnv *env,
    jobject thiz,
    jint port
) {
    (void)env;
    (void)thiz;
    int safe_port = (port > 0 && port <= 65535) ? (int)port : 0;
    __atomic_store_n(&goodtunnel_doh_port, safe_port, __ATOMIC_RELEASE);
}
