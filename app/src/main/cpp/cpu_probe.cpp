// CPU and kernel probes. Read-only: auxiliary vector, sysfs, uname, getrlimit, memfd_create.
#include <cerrno>
#include <cstdio>
#include <cstring>
#include <fcntl.h>
#include <string>
#include <sys/auxv.h>
#include <sys/mman.h>
#include <sys/resource.h>
#include <sys/syscall.h>
#include <sys/utsname.h>
#include <unistd.h>

#include "probes.h"

namespace {

struct Cap {
    const char* name;
    int word;  // 1 = AT_HWCAP, 2 = AT_HWCAP2
    unsigned long bit;
};

// arm64 asm/hwcap.h
const Cap kCaps[] = {
    {"fp", 1, 1UL << 0},        {"asimd", 1, 1UL << 1},     {"aes", 1, 1UL << 3},
    {"pmull", 1, 1UL << 4},     {"sha1", 1, 1UL << 5},      {"sha2", 1, 1UL << 6},
    {"crc32", 1, 1UL << 7},     {"atomics", 1, 1UL << 8},   {"fphp", 1, 1UL << 9},
    {"asimdhp", 1, 1UL << 10},  {"cpuid", 1, 1UL << 11},    {"asimdrdm", 1, 1UL << 12},
    {"jscvt", 1, 1UL << 13},    {"fcma", 1, 1UL << 14},     {"lrcpc", 1, 1UL << 15},
    {"dcpop", 1, 1UL << 16},    {"sha3", 1, 1UL << 17},     {"asimddp", 1, 1UL << 20},
    {"sha512", 1, 1UL << 21},   {"sve", 1, 1UL << 22},      {"asimdfhm", 1, 1UL << 23},
    {"dit", 1, 1UL << 24},      {"uscat", 1, 1UL << 25},    {"ilrcpc", 1, 1UL << 26},
    {"flagm", 1, 1UL << 27},    {"ssbs", 1, 1UL << 28},     {"sb", 1, 1UL << 29},
    {"paca", 1, 1UL << 30},     {"pacg", 1, 1UL << 31},     {"dcpodp", 2, 1UL << 0},
    {"sve2", 2, 1UL << 1},      {"bti", 2, 1UL << 17},      {"mte", 2, 1UL << 18},
};

std::string readLine(const char* path) {
    FILE* f = fopen(path, "re");
    if (!f) return std::string("!") + strerror(errno);
    char buf[256] = {0};
    if (!fgets(buf, sizeof buf, f)) buf[0] = 0;
    fclose(f);
    std::string s(buf);
    while (!s.empty() && (s.back() == '\n' || s.back() == '\r' || s.back() == ' ')) s.pop_back();
    return s;
}

std::string num(long long v) { return std::to_string(v); }

std::string rlim(int which) {
    struct rlimit r {};
    if (getrlimit(which, &r) != 0) return "null";
    auto v = [](rlim_t x) { return x == RLIM_INFINITY ? std::string("-1") : std::to_string((unsigned long long)x); };
    return "{\"cur\":" + v(r.rlim_cur) + ",\"max\":" + v(r.rlim_max) + "}";
}

}  // namespace

namespace probes {

std::string cpu() {
    unsigned long hw1 = getauxval(AT_HWCAP);
    unsigned long hw2 = getauxval(AT_HWCAP2);
    std::string o = "{\"hwcap\":" + num((long long)hw1) + ",\"hwcap2\":" + num((long long)hw2) + ",\"features\":[";
    bool first = true;
    for (const auto& c : kCaps) {
        unsigned long w = c.word == 1 ? hw1 : hw2;
        if (w & c.bit) {
            if (!first) o += ",";
            o += jstr(c.name);
            first = false;
        }
    }
    o += "],\"cores\":[";
    long n = sysconf(_SC_NPROCESSORS_CONF);
    for (long i = 0; i < n; i++) {
        char p[160];
        if (i) o += ",";
        snprintf(p, sizeof p, "/sys/devices/system/cpu/cpu%ld/regs/identification/midr_el1", i);
        std::string midr = readLine(p);
        snprintf(p, sizeof p, "/sys/devices/system/cpu/cpu%ld/cpufreq/cpuinfo_max_freq", i);
        std::string maxf = readLine(p);
        o += "{\"index\":" + num(i) + ",\"midr\":" + jstr(midr) + ",\"maxKhz\":" + jstr(maxf) + "}";
    }
    o += "],\"pageSize\":" + num(sysconf(_SC_PAGESIZE)) + "}";
    return o;
}

std::string kernel() {
    struct utsname u {};
    uname(&u);
    std::string o = "{\"sysname\":" + jstr(u.sysname) + ",\"release\":" + jstr(u.release) +
                    ",\"version\":" + jstr(u.version) + ",\"machine\":" + jstr(u.machine);

    // memfd_create: xnuhost backs the guest's RAM with one.
    int fd = (int)syscall(__NR_memfd_create, "ipados6-probe", 1 /* MFD_CLOEXEC */);
    std::string memfd;
    if (fd >= 0) {
        memfd = ftruncate(fd, 1 << 20) == 0 ? "ok" : std::string("ftruncate: ") + strerror(errno);
        close(fd);
    } else {
        memfd = strerror(errno);
    }
    o += ",\"memfd\":" + jstr(memfd);

    // /dev/udmabuf: turns memfd pages into a dma-buf for the GPU (Linux 5.x and newer).
    int ud = open("/dev/udmabuf", O_RDWR | O_CLOEXEC);
    std::string udmabuf = ud >= 0 ? "ok" : strerror(errno);
    if (ud >= 0) close(ud);
    o += ",\"udmabuf\":" + jstr(udmabuf);

    o += ",\"maxMapCount\":" + jstr(readLine("/proc/sys/vm/max_map_count"));
    o += ",\"pidMax\":" + jstr(readLine("/proc/sys/kernel/pid_max"));
    o += ",\"rlimitNproc\":" + rlim(RLIMIT_NPROC);
    o += ",\"rlimitNofile\":" + rlim(RLIMIT_NOFILE);
    o += ",\"rlimitAs\":" + rlim(RLIMIT_AS);
    o += ",\"rlimitMemlock\":" + rlim(RLIMIT_MEMLOCK);
    o += "}";
    return o;
}

}  // namespace probes
