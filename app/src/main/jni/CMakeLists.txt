cmake_minimum_required(VERSION 3.22.1)
project(hev-socks5-tunnel C ASM)

set(HEV_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/hev-socks5-tunnel")
set(HEV_COMMON_FLAGS -O3 -fno-stack-clash-protection)
if(ANDROID_ABI STREQUAL "armeabi-v7a")
    list(APPEND HEV_COMMON_FLAGS -mfpu=neon)
endif()

# --- yaml static library (libyaml 0.2.5, MIT License) ---
file(GLOB_RECURSE YAML_SRC
    "${HEV_ROOT}/third-part/yaml/src/*.c"
)
add_library(yaml STATIC ${YAML_SRC})
target_include_directories(yaml PUBLIC
    "${HEV_ROOT}/third-part/yaml/include"
    "${HEV_ROOT}/third-part/yaml/src"
)
target_compile_options(yaml PRIVATE
    ${HEV_COMMON_FLAGS}
    -DYAML_VERSION_MAJOR=0
    -DYAML_VERSION_MINOR=2
    -DYAML_VERSION_PATCH=5
    -DYAML_VERSION_STRING="0.2.5"
)

# --- lwip static library (BSD-3-Clause License) ---
file(GLOB_RECURSE LWIP_SRC
    "${HEV_ROOT}/third-part/lwip/src/*.c"
)
add_library(lwip STATIC ${LWIP_SRC})
target_include_directories(lwip PUBLIC
    "${HEV_ROOT}/third-part/lwip/src/include"
    "${HEV_ROOT}/third-part/lwip/src/ports/include"
)
target_compile_options(lwip PRIVATE
    ${HEV_COMMON_FLAGS}
    -DFD_SET_DEFINED
    -DSOCKLEN_T_DEFINED
)

# --- hev-task-system static library (MIT License) ---
# Only compile uppercase hev-task-execute.S (which #includes the target arch .s file).
# Globbing *.S on Windows is case-insensitive and mistakenly pulls in other architectures' .s files.
file(GLOB_RECURSE TASK_SRC
    "${HEV_ROOT}/third-part/hev-task-system/src/*.c"
)
list(APPEND TASK_SRC
    "${HEV_ROOT}/third-part/hev-task-system/src/kern/task/hev-task-execute.S"
)
add_library(hev-task-system STATIC ${TASK_SRC})
target_include_directories(hev-task-system PUBLIC
    "${HEV_ROOT}/third-part/hev-task-system/include"
    "${HEV_ROOT}/third-part/hev-task-system/src"
)
target_compile_options(hev-task-system PRIVATE
    ${HEV_COMMON_FLAGS}
    -fvisibility=hidden
    -DENABLE_STACK_OVERFLOW_DETECTION
    -DENABLE_IO_SPLICE_SYSCALL
    -DCONFIG_STACK_BACKEND=STACK_MMAP
    -DCONFIG_STACK_OVERFLOW_DETECTION=1
    -DCONFIG_MEMALLOC_SLICE_ALIGN=16
    -DCONFIG_MEMALLOC_SLICE_MAX_SIZE=4096
    -DCONFIG_MEMALLOC_SLICE_MAX_COUNT=1000
    -DCONFIG_SCHED_CLOCK=CLOCK_NONE
    -DCONFIG_SCHED_IO_POLL_INTERVAL=50000
)

# --- hev-socks5-tunnel shared library (MIT License, v2.21.0) ---
file(GLOB_RECURSE HEV_SRC
    "${HEV_ROOT}/src/*.c"
)
add_library(hev-socks5-tunnel SHARED ${HEV_SRC})
target_include_directories(hev-socks5-tunnel PRIVATE
    "${HEV_ROOT}/src"
    "${HEV_ROOT}/src/misc"
    "${HEV_ROOT}/src/core/include"
    "${HEV_ROOT}/third-part/yaml/include"
    "${HEV_ROOT}/third-part/lwip/src/include"
    "${HEV_ROOT}/third-part/lwip/src/ports/include"
    "${HEV_ROOT}/third-part/hev-task-system/include"
)
target_compile_options(hev-socks5-tunnel PRIVATE
    ${HEV_COMMON_FLAGS}
    -DFD_SET_DEFINED
    -DSOCKLEN_T_DEFINED
    -DENABLE_LIBRARY
    -DCOMMIT_ID="2.21.0"
)
target_link_options(hev-socks5-tunnel PRIVATE
    -Wl,-z,max-page-size=16384
    -Wl,-z,common-page-size=16384
)
target_link_libraries(hev-socks5-tunnel PRIVATE
    yaml
    lwip
    hev-task-system
)
