// KGSL probe (Qualcomm's GPU kernel driver, /dev/kgsl-3d0).
//
// The hosted engine of the reference project hands the guest's RAM, which lives in a memfd whose descriptor
// stays open, to the GPU as a host pointer. ASoftware found that msm-5.4 and older KGSL refuse that (EINVAL)
// while 5.10 and newer accept it. This probe measures exactly that on this device: one 2 MiB anonymous
// mapping (control) and one 2 MiB shared memfd mapping, each imported with IOCTL_KGSL_GPUOBJ_IMPORT
// (KGSL_USER_MEM_TYPE_ADDR) and freed again at once. Nothing is submitted to the GPU.
#include <cerrno>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fcntl.h>
#include <string>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/syscall.h>
#include <unistd.h>

#include "probes.h"

namespace {

constexpr unsigned kKgslIocType = 0x09;

struct kgsl_device_getproperty {
    unsigned int type;
    void* value;
    size_t sizebytes;
};

struct kgsl_devinfo {
    unsigned int device_id;
    unsigned int chip_id;
    unsigned int mmu_enabled;
    unsigned long gmem_gpubaseaddr;
    unsigned int gpu_id;
    size_t gmem_sizebytes;
};

struct kgsl_gpuobj_import {
    uint64_t priv;
    uint64_t priv_len;
    uint64_t flags;
    unsigned int type;
    unsigned int id;
};

struct kgsl_gpuobj_import_useraddr {
    uint64_t virtaddr;
};

struct kgsl_gpuobj_free {
    uint64_t flags;
    uint64_t priv;
    unsigned int id;
    unsigned int type;
    unsigned int len;
};

constexpr unsigned kPropDeviceInfo = 0x1;
constexpr unsigned kUserMemTypeAddr = 0x2;

#define IOCTL_KGSL_DEVICE_GETPROPERTY _IOWR(kKgslIocType, 0x2, struct kgsl_device_getproperty)
#define IOCTL_KGSL_GPUOBJ_FREE _IOW(kKgslIocType, 0x46, struct kgsl_gpuobj_free)
#define IOCTL_KGSL_GPUOBJ_IMPORT _IOWR(kKgslIocType, 0x48, struct kgsl_gpuobj_import)

constexpr size_t kSize = 2u << 20;

std::string tryImport(int kfd, void* addr) {
    kgsl_gpuobj_import_useraddr ua{reinterpret_cast<uint64_t>(addr)};
    kgsl_gpuobj_import imp{};
    imp.priv = reinterpret_cast<uint64_t>(&ua);
    imp.priv_len = kSize;
    imp.flags = 0;
    imp.type = kUserMemTypeAddr;
    if (ioctl(kfd, IOCTL_KGSL_GPUOBJ_IMPORT, &imp) != 0) {
        int e = errno;
        return std::string("{\"ok\":false,\"errno\":") + std::to_string(e) + ",\"error\":" + probes::jstr(strerror(e)) + "}";
    }
    kgsl_gpuobj_free fr{};
    fr.id = imp.id;
    int freed = ioctl(kfd, IOCTL_KGSL_GPUOBJ_FREE, &fr);
    return std::string("{\"ok\":true,\"id\":") + std::to_string(imp.id) + ",\"freed\":" + (freed == 0 ? "true" : "false") + "}";
}

}  // namespace

namespace probes {

std::string kgsl() {
    int kfd = open("/dev/kgsl-3d0", O_RDWR | O_CLOEXEC);
    if (kfd < 0) {
        int e = errno;
        return "{\"open\":false,\"error\":" + jstr(strerror(e)) + "}";
    }
    std::string o = "{\"open\":true";

    kgsl_devinfo info{};
    kgsl_device_getproperty gp{kPropDeviceInfo, &info, sizeof info};
    if (ioctl(kfd, IOCTL_KGSL_DEVICE_GETPROPERTY, &gp) == 0) {
        char chip[32];
        snprintf(chip, sizeof chip, "0x%08x", info.chip_id);
        o += ",\"deviceId\":" + std::to_string(info.device_id) + ",\"chipId\":" + jstr(chip) +
             ",\"gpuId\":" + std::to_string(info.gpu_id) + ",\"mmu\":" + std::to_string(info.mmu_enabled) +
             ",\"gmemBytes\":" + std::to_string((unsigned long long)info.gmem_sizebytes);
    } else {
        o += ",\"devinfoError\":" + jstr(strerror(errno));
    }

    // Control: anonymous private memory.
    void* anon = mmap(nullptr, kSize, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (anon != MAP_FAILED) {
        memset(anon, 0x5a, kSize);
        o += ",\"importAnon\":" + tryImport(kfd, anon);
        munmap(anon, kSize);
    } else {
        o += ",\"importAnon\":null";
    }

    // The hosted engine's case: a shared memfd mapping whose descriptor is still open.
    int mfd = (int)syscall(__NR_memfd_create, "ipados6-kgsl", 1 /* MFD_CLOEXEC */);
    if (mfd >= 0 && ftruncate(mfd, kSize) == 0) {
        void* shared = mmap(nullptr, kSize, PROT_READ | PROT_WRITE, MAP_SHARED, mfd, 0);
        if (shared != MAP_FAILED) {
            memset(shared, 0xa5, kSize);
            o += ",\"importMemfd\":" + tryImport(kfd, shared);
            munmap(shared, kSize);
        } else {
            o += ",\"importMemfd\":null";
        }
    } else {
        o += ",\"importMemfd\":null";
    }
    if (mfd >= 0) close(mfd);

    close(kfd);
    return o + "}";
}

}  // namespace probes
