#include <jni.h>
#include <cstdio>
#include "probes.h"

namespace probes {
std::string jstr(const std::string& s) {
    std::string o = "\"";
    for (unsigned char c : s) {
        switch (c) {
            case '"': o += "\\\""; break;
            case '\\': o += "\\\\"; break;
            case '\n': o += "\\n"; break;
            case '\r': o += "\\r"; break;
            case '\t': o += "\\t"; break;
            default:
                if (c < 0x20) {
                    char b[8];
                    snprintf(b, sizeof b, "\\u%04x", c);
                    o += b;
                } else {
                    o += static_cast<char>(c);
                }
        }
    }
    return o + "\"";
}
}  // namespace probes

static jstring out(JNIEnv* env, const std::string& s) { return env->NewStringUTF(s.c_str()); }

extern "C" {
JNIEXPORT jstring JNICALL Java_com_bxiidn_ipados6_core_hw_NativeProbes_cpuJson(JNIEnv* env, jclass) {
    return out(env, probes::cpu());
}
JNIEXPORT jstring JNICALL Java_com_bxiidn_ipados6_core_hw_NativeProbes_kernelJson(JNIEnv* env, jclass) {
    return out(env, probes::kernel());
}
JNIEXPORT jstring JNICALL Java_com_bxiidn_ipados6_core_hw_NativeProbes_kgslJson(JNIEnv* env, jclass) {
    return out(env, probes::kgsl());
}
JNIEXPORT jstring JNICALL Java_com_bxiidn_ipados6_core_hw_NativeProbes_vulkanJson(JNIEnv* env, jclass) {
    return out(env, probes::vulkan());
}
}
