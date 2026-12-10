cmake_minimum_required(VERSION 3.22.1)
project(ipados6native C CXX)

add_library(ipados6native SHARED
    jni_entry.cpp
    cpu_probe.cpp
    kgsl_probe.cpp
    vulkan_probe.cpp
    display_bridge.cpp)

target_compile_options(ipados6native PRIVATE -O2 -fvisibility=hidden)
target_link_libraries(ipados6native android log dl)
