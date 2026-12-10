// iPadOS6 native probes: each returns a small JSON object as text.
// The probes only read or try things the app sandbox allows; none of them changes the system.
#pragma once
#include <string>

namespace probes {

// CPU features from the kernel's auxiliary vector (HWCAP/HWCAP2) and MIDR of every core.
std::string cpu();

// uname, memfd, udmabuf, userfaultfd, and the RLIMITs that matter for a hosted kernel.
std::string kernel();

// /dev/kgsl-3d0: device info (chip id, GMEM) and whether KGSL accepts a host pointer
// into anonymous memory and into a memfd whose descriptor stays open (the hosted engine's case).
std::string kgsl();

// Vulkan instance and physical devices: names, versions, driver, memory heaps, key extensions.
std::string vulkan();

// Small JSON helpers.
std::string jstr(const std::string& s);

}  // namespace probes
