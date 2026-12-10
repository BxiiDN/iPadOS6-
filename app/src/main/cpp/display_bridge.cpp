// The session's screen: a client of xnuhost's shm display (OneiOS runtime/xnuhost/src/display.rs, the xhd protocol,
// MIT), drawing into the app's SurfaceView. No root, no SurfaceControl: xnuhost keeps the guest's frame in a memfd,
// sends it once over <session>/display.sock (SOCK_SEQPACKET, SCM_RIGHTS) and then one message per changed rectangle;
// each one is copied from the memfd into the window's buffer (B,G,R,X -> R,G,B,X) and posted.
//
//   hello  { "XHD1", u32 width, u32 height, u32 stride, u32 format } + memfd     format 1: B,G,R,X 8-bit sRGB
//   flush  { "XHDF", u32 x, u32 y, u32 w, u32 h }
//   panel  { "XHDP", u32 width, u32 height, u32 hz, u32 flags }  (from us, once, straight after connecting; flags 0:
//          no direct copy from guest RAM)
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <jni.h>
#include <poll.h>
#include <pthread.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>
#include <atomic>
#include <cstdint>
#include <string>

#define TAG "iPadOS6-display"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

namespace {

struct Client {
    std::string path;
    ANativeWindow *window = nullptr;
    int panel_w = 0, panel_h = 0, hz = 60;
    std::atomic<bool> stop{false};
    std::atomic<uint64_t> frames{0};
    std::atomic<uint32_t> width{0}, height{0}, format{0};
    std::atomic<int> state{0};  // 0 waiting, 1 connected, 2 showing, -1 bad format
    pthread_t thread{};
};

bool magic(const uint8_t *b, const char *m) { return memcmp(b, m, 4) == 0; }
uint32_t u32(const uint8_t *b, int i) { uint32_t v; memcpy(&v, b + 4 + 4 * i, 4); return v; }

int connect_once(const std::string &path) {
    int fd = socket(AF_UNIX, SOCK_SEQPACKET | SOCK_CLOEXEC, 0);
    if (fd < 0) return -1;
    sockaddr_un a{};
    a.sun_family = AF_UNIX;
    if (path.size() >= sizeof(a.sun_path)) { close(fd); return -1; }
    memcpy(a.sun_path, path.c_str(), path.size() + 1);
    if (connect(fd, reinterpret_cast<sockaddr *>(&a), sizeof(a)) != 0) { close(fd); return -1; }
    return fd;
}

// B,G,R,X rows of the memfd into the window's R,G,B,X buffer, the rectangle only.
void blit(const uint8_t *src, uint32_t stride, uint32_t fw, uint32_t fh, ANativeWindow *win, int x, int y, int w, int h) {
    ARect dirty{x, y, x + w, y + h};
    ANativeWindow_Buffer buf;
    if (ANativeWindow_lock(win, &buf, &dirty) != 0) return;
    // the window may ask for more than we said (its older buffer): copy what it returned
    int x0 = dirty.left < 0 ? 0 : dirty.left, y0 = dirty.top < 0 ? 0 : dirty.top;
    int x1 = dirty.right > (int)fw ? (int)fw : dirty.right, y1 = dirty.bottom > (int)fh ? (int)fh : dirty.bottom;
    if (x1 > buf.width) x1 = buf.width;
    if (y1 > buf.height) y1 = buf.height;
    for (int r = y0; r < y1; r++) {
        const uint32_t *s = reinterpret_cast<const uint32_t *>(src + (size_t)r * stride) + x0;
        uint32_t *d = reinterpret_cast<uint32_t *>(buf.bits) + (size_t)r * buf.stride + x0;
        for (int c = x0; c < x1; c++) {
            uint32_t p = *s++;
            *d++ = (p & 0xff00ff00u) | ((p & 0xffu) << 16) | ((p >> 16) & 0xffu);
        }
    }
    ANativeWindow_unlockAndPost(win);
}

void *run(void *arg) {
    auto *c = static_cast<Client *>(arg);
    while (!c->stop.load()) {
        int fd = connect_once(c->path);
        if (fd < 0) { usleep(300 * 1000); continue; }
        c->state = 1;
        uint8_t panel[20];
        memcpy(panel, "XHDP", 4);
        uint32_t pv[4] = {(uint32_t)c->panel_w, (uint32_t)c->panel_h, (uint32_t)c->hz, 0};
        memcpy(panel + 4, pv, 16);
        send(fd, panel, sizeof(panel), MSG_NOSIGNAL);
        uint8_t *map = nullptr;
        size_t map_len = 0;
        uint32_t fw = 0, fh = 0, stride = 0;
        while (!c->stop.load()) {
            pollfd p{fd, POLLIN, 0};
            int pr = poll(&p, 1, 200);
            if (pr == 0) continue;
            if (pr < 0) break;
            uint8_t msg[64];
            char cbuf[CMSG_SPACE(sizeof(int))];
            iovec iov{msg, sizeof(msg)};
            msghdr mh{};
            mh.msg_iov = &iov;
            mh.msg_iovlen = 1;
            mh.msg_control = cbuf;
            mh.msg_controllen = sizeof(cbuf);
            ssize_t n = recvmsg(fd, &mh, MSG_CMSG_CLOEXEC);
            if (n <= 0) break;
            int passed = -1;
            for (cmsghdr *cm = CMSG_FIRSTHDR(&mh); cm; cm = CMSG_NXTHDR(&mh, cm))
                if (cm->cmsg_level == SOL_SOCKET && cm->cmsg_type == SCM_RIGHTS) memcpy(&passed, CMSG_DATA(cm), sizeof(int));
            if (n >= 20 && magic(msg, "XHD1")) {
                if (map) { munmap(map, map_len); map = nullptr; }
                fw = u32(msg, 0); fh = u32(msg, 1); stride = u32(msg, 2);
                uint32_t format = u32(msg, 3);
                c->width = fw; c->height = fh; c->format = format;
                if (passed < 0 || format != 1 || stride < fw * 4) { c->state = -1; if (passed >= 0) close(passed); continue; }
                map_len = (size_t)stride * fh;
                void *m = mmap(nullptr, map_len, PROT_READ, MAP_SHARED, passed, 0);
                close(passed);
                if (m == MAP_FAILED) { map = nullptr; c->state = -1; continue; }
                map = static_cast<uint8_t *>(m);
                ANativeWindow_setBuffersGeometry(c->window, (int32_t)fw, (int32_t)fh, WINDOW_FORMAT_RGBX_8888);
                LOGI("hello: %ux%u stride %u format %u", fw, fh, stride, format);
                blit(map, stride, fw, fh, c->window, 0, 0, (int)fw, (int)fh);
                c->state = 2;
                c->frames++;
            } else if (passed >= 0) {
                close(passed);  // the direct path's memfds: we did not ask for it
            } else if (n >= 20 && magic(msg, "XHDF") && map) {
                int x = (int)u32(msg, 0), y = (int)u32(msg, 1), w = (int)u32(msg, 2), h = (int)u32(msg, 3);
                blit(map, stride, fw, fh, c->window, x, y, w, h);
                c->frames++;
            }
        }
        if (map) munmap(map, map_len);
        close(fd);
        if (c->state.load() != -1) c->state = 0;
        if (!c->stop.load()) usleep(300 * 1000);
    }
    return nullptr;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_bxiidn_ipados6_core_session_DisplayBridge_nStart(
        JNIEnv *env, jclass, jstring socketPath, jobject surface, jint panelW, jint panelH, jint hz) {
    auto *c = new Client();
    const char *p = env->GetStringUTFChars(socketPath, nullptr);
    c->path = p;
    env->ReleaseStringUTFChars(socketPath, p);
    c->window = ANativeWindow_fromSurface(env, surface);
    if (!c->window) { delete c; return 0; }
    c->panel_w = panelW; c->panel_h = panelH; c->hz = hz;
    if (pthread_create(&c->thread, nullptr, run, c) != 0) { ANativeWindow_release(c->window); delete c; return 0; }
    return reinterpret_cast<jlong>(c);
}

/** {state, width, height, format, frames} */
JNIEXPORT jlongArray JNICALL Java_com_bxiidn_ipados6_core_session_DisplayBridge_nInfo(JNIEnv *env, jclass, jlong h) {
    jlongArray a = env->NewLongArray(5);
    if (!h) return a;
    auto *c = reinterpret_cast<Client *>(h);
    jlong v[5] = {c->state.load(), c->width.load(), c->height.load(), c->format.load(), (jlong)c->frames.load()};
    env->SetLongArrayRegion(a, 0, 5, v);
    return a;
}

JNIEXPORT void JNICALL Java_com_bxiidn_ipados6_core_session_DisplayBridge_nStop(JNIEnv *, jclass, jlong h) {
    if (!h) return;
    auto *c = reinterpret_cast<Client *>(h);
    c->stop = true;
    pthread_join(c->thread, nullptr);
    ANativeWindow_release(c->window);
    delete c;
}

}  // extern "C"
