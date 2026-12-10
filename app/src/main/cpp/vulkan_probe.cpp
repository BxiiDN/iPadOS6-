// Vulkan probe: loads the system's libvulkan.so at run time and lists what the GPU driver offers.
#define VK_NO_PROTOTYPES 1
#include <vulkan/vulkan.h>

#include <dlfcn.h>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include "probes.h"

namespace {

const char* kWanted[] = {
    "VK_KHR_external_memory_fd",
    "VK_EXT_external_memory_host",
    "VK_EXT_external_memory_dma_buf",
    "VK_ANDROID_external_memory_android_hardware_buffer",
    "VK_KHR_timeline_semaphore",
    "VK_EXT_descriptor_indexing",
    "VK_KHR_sampler_ycbcr_conversion",
    "VK_KHR_dynamic_rendering",
    "VK_EXT_custom_border_color",
};

std::string ver(uint32_t v) {
    return std::to_string(VK_API_VERSION_MAJOR(v)) + "." + std::to_string(VK_API_VERSION_MINOR(v)) + "." +
           std::to_string(VK_API_VERSION_PATCH(v));
}

}  // namespace

namespace probes {

std::string vulkan() {
    void* lib = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    if (!lib) {
        const char* err = dlerror();
        return "{\"loaded\":false,\"error\":" + jstr(err ? err : "dlopen") + "}";
    }
    auto gipa = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(lib, "vkGetInstanceProcAddr"));
    if (!gipa) {
        dlclose(lib);
        return "{\"loaded\":false,\"error\":\"no vkGetInstanceProcAddr\"}";
    }
    uint32_t instVer = VK_API_VERSION_1_0;
    auto enumVer = reinterpret_cast<PFN_vkEnumerateInstanceVersion>(gipa(nullptr, "vkEnumerateInstanceVersion"));
    if (enumVer) enumVer(&instVer);

    auto createInstance = reinterpret_cast<PFN_vkCreateInstance>(gipa(nullptr, "vkCreateInstance"));
    VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    app.pApplicationName = "iPadOS6 probe";
    app.apiVersion = instVer >= VK_API_VERSION_1_1 ? VK_API_VERSION_1_1 : VK_API_VERSION_1_0;
    VkInstanceCreateInfo ci{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    ci.pApplicationInfo = &app;
    VkInstance inst = VK_NULL_HANDLE;
    VkResult r = createInstance ? createInstance(&ci, nullptr, &inst) : VK_ERROR_INITIALIZATION_FAILED;
    if (r != VK_SUCCESS) {
        dlclose(lib);
        return "{\"loaded\":true,\"instance\":false,\"result\":" + std::to_string((int)r) + "}";
    }

    auto enumDevs = reinterpret_cast<PFN_vkEnumeratePhysicalDevices>(gipa(inst, "vkEnumeratePhysicalDevices"));
    auto getProps = reinterpret_cast<PFN_vkGetPhysicalDeviceProperties>(gipa(inst, "vkGetPhysicalDeviceProperties"));
    auto getMem = reinterpret_cast<PFN_vkGetPhysicalDeviceMemoryProperties>(gipa(inst, "vkGetPhysicalDeviceMemoryProperties"));
    auto enumExt = reinterpret_cast<PFN_vkEnumerateDeviceExtensionProperties>(gipa(inst, "vkEnumerateDeviceExtensionProperties"));
    auto destroy = reinterpret_cast<PFN_vkDestroyInstance>(gipa(inst, "vkDestroyInstance"));

    std::string o = "{\"loaded\":true,\"instance\":true,\"instanceVersion\":" + jstr(ver(instVer)) + ",\"devices\":[";
    uint32_t n = 0;
    if (enumDevs) enumDevs(inst, &n, nullptr);
    std::vector<VkPhysicalDevice> devs(n);
    if (n && enumDevs) enumDevs(inst, &n, devs.data());
    for (uint32_t i = 0; i < n; i++) {
        VkPhysicalDeviceProperties p{};
        getProps(devs[i], &p);
        char ids[64];
        snprintf(ids, sizeof ids, "0x%04x:0x%08x", p.vendorID, p.deviceID);
        if (i) o += ",";
        o += "{\"name\":" + jstr(p.deviceName) + ",\"api\":" + jstr(ver(p.apiVersion)) +
             ",\"driverVersion\":" + std::to_string(p.driverVersion) + ",\"ids\":" + jstr(ids) +
             ",\"type\":" + std::to_string((int)p.deviceType) +
             ",\"maxImage2D\":" + std::to_string(p.limits.maxImageDimension2D);

        VkPhysicalDeviceMemoryProperties mp{};
        if (getMem) getMem(devs[i], &mp);
        o += ",\"heaps\":[";
        for (uint32_t h = 0; h < mp.memoryHeapCount; h++) {
            if (h) o += ",";
            o += "{\"bytes\":" + std::to_string((unsigned long long)mp.memoryHeaps[h].size) +
                 ",\"deviceLocal\":" + ((mp.memoryHeaps[h].flags & VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) ? "true" : "false") + "}";
        }
        o += "]";

        uint32_t en = 0;
        if (enumExt) enumExt(devs[i], nullptr, &en, nullptr);
        std::vector<VkExtensionProperties> ext(en);
        if (en && enumExt) enumExt(devs[i], nullptr, &en, ext.data());
        o += ",\"extensionCount\":" + std::to_string(en) + ",\"keyExtensions\":{";
        bool first = true;
        for (const char* w : kWanted) {
            bool has = false;
            for (const auto& e : ext) {
                if (strcmp(e.extensionName, w) == 0) { has = true; break; }
            }
            if (!first) o += ",";
            o += jstr(w) + ":" + (has ? "true" : "false");
            first = false;
        }
        o += "}}";
    }
    o += "]}";
    if (destroy) destroy(inst, nullptr);
    dlclose(lib);
    return o;
}

}  // namespace probes
