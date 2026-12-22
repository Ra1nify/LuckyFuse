cmake_minimum_required(VERSION 3.22.1)

project("luckyfuse-native")

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_C_STANDARD 11)

# The upstream CMakeLists passes `-Weverything -Werror`, written for the NDK 23 toolchain; newer
# clang emits more warnings there and fails the build. `-Wno-everything` neutralises the diagnostics
# without touching the submodule. It has to come from CMAKE_C_FLAGS because the target's own options
# are applied after it.
set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -Wno-everything")
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -Wno-everything")

# The upstream version script lists two interceptor glues that only exist for arm32
# (`arch/arm/sh_glue.S`). Building arm64 alone leaves them undefined, which lld rejects by default.
add_link_options("-Wl,--undefined-version")

# Build ShadowHook from the submodule, then the JNI bridge on top of it.
add_subdirectory(ShadowHook/shadowhook/src/main/cpp
                 ${CMAKE_CURRENT_BINARY_DIR}/shadowhook)

add_library(luckyfuse SHARED luckyfuse.c)

target_include_directories(luckyfuse PRIVATE
        ShadowHook/shadowhook/src/main/cpp/include)

target_link_libraries(luckyfuse
        shadowhook
        log
        android)

target_compile_options(luckyfuse PRIVATE
        -Os
        -ffunction-sections
        -fdata-sections
        -fvisibility=hidden)
