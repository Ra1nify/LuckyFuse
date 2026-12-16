# DexKit native build (thin wrapper).
cmake_minimum_required(VERSION 3.4.1)
project(dexkit)

set(CMAKE_CXX_STANDARD 20)
option(DEXKIT_ENABLE_INTERNAL_METRICS "Compile internal metrics into core" OFF)

# Code size and symbol visibility.
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -Os -ffunction-sections -fdata-sections -fvisibility=hidden -fvisibility-inlines-hidden")
set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -Os -ffunction-sections -fdata-sections -fvisibility=hidden")

# Remove unused sections and debug symbols.
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,--gc-sections -Wl,--strip-all -s")

# Upstream Core library.
add_subdirectory(DexKit/Core Core)

add_library(dexkit SHARED
        DexKit/dexkit/src/main/cpp/native-bridge.cpp)

if (DEXKIT_ENABLE_INTERNAL_METRICS)
    target_sources(dexkit PRIVATE DexKit/dexkit/src/main/cpp/native-bridge-metrics.cpp)
endif ()

set_target_properties(dexkit PROPERTIES
    C_VISIBILITY_PRESET hidden
    CXX_VISIBILITY_PRESET hidden
    VISIBILITY_INLINES_HIDDEN ON
)

find_library(log-lib log)

target_link_libraries(dexkit
        dexkit_static
        z
        ${log-lib})

