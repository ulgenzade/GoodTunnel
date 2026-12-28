cmake_minimum_required(VERSION 3.22.1)
project(goodtunnel_jni LANGUAGES C ASM)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)

set(NATIVE_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../../native")
set(BYEDPI_DIR "${NATIVE_ROOT}/byedpi")
set(HEV_DIR "${NATIVE_ROOT}/hev-socks5-tunnel")

# ------------------------------------------------------------------------------
# 1. yaml (static)
# ------------------------------------------------------------------------------
file(GLOB YAML_SOURCES
    "${HEV_DIR}/third-part/yaml/src/*.c"
)

add_library(yaml_static STATIC ${YAML_SOURCES})
target_include_directories(yaml_static
    PUBLIC
        "${HEV_DIR}/third-part/yaml/include"
    PRIVATE
        "${HEV_DIR}/third-part/yaml/src"
)
target_compile_definitions(yaml_static PRIVATE
    YAML_VERSION_MAJOR=0
    YAML_VERSION_MINOR=2
    YAML_VERSION_PATCH=5
    YAML_VERSION_STRING="0.2.5"
)
target_compile_options(yaml_static PRIVATE
    -fno-stack-clash-protection
    -Wno-unused-parameter
    -Wno-sign-compare
)
if(ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_options(yaml_static PRIVATE -mfpu=neon)
endif()

# ------------------------------------------------------------------------------
# 2. lwip (static)
# ------------------------------------------------------------------------------
file(GLOB_RECURSE LWIP_SOURCES
    "${HEV_DIR}/third-part/lwip/src/*.c"
)

add_library(lwip_static STATIC ${LWIP_SOURCES})
target_include_directories(lwip_static
    PUBLIC
        "${HEV_DIR}/third-part/lwip/src/include"
        "${HEV_DIR}/third-part/lwip/src/ports/include"
)
target_compile_definitions(lwip_static PRIVATE
    FD_SET_DEFINED
    SOCKLEN_T_DEFINED
)
target_compile_options(lwip_static PRIVATE
    -fno-stack-clash-protection
    -Wno-unused-parameter
    -Wno-sign-compare
)
if(ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_options(lwip_static PRIVATE -mfpu=neon)
endif()

# ------------------------------------------------------------------------------
# 3. hev-task-system (static)
# ------------------------------------------------------------------------------
file(GLOB_RECURSE HEV_TASK_SOURCES
    "${HEV_DIR}/third-part/hev-task-system/src/*.c"
)
list(APPEND HEV_TASK_SOURCES
    "${HEV_DIR}/third-part/hev-task-system/src/kern/task/hev-task-execute.S"
)

add_library(hev_task_system_static STATIC ${HEV_TASK_SOURCES})
target_include_directories(hev_task_system_static
    PUBLIC
        "${HEV_DIR}/third-part/hev-task-system/include"
    PRIVATE
        "${HEV_DIR}/third-part/hev-task-system/src"
)
target_compile_definitions(hev_task_system_static PRIVATE
    ENABLE_STACK_OVERFLOW_DETECTION
    ENABLE_IO_SPLICE_SYSCALL
    CONFIG_STACK_BACKEND=STACK_MMAP
    CONFIG_STACK_OVERFLOW_DETECTION=1
    CONFIG_MEMALLOC_SLICE_ALIGN=16
    CONFIG_MEMALLOC_SLICE_MAX_SIZE=4096
    CONFIG_MEMALLOC_SLICE_MAX_COUNT=1000
    CONFIG_SCHED_CLOCK=CLOCK_NONE
    CONFIG_SCHED_IO_POLL_INTERVAL=50000
)
target_compile_options(hev_task_system_static PRIVATE
    -fno-stack-clash-protection
    -fvisibility=hidden
    -Wno-unused-parameter
)
if(ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_options(hev_task_system_static PRIVATE -mfpu=neon)
endif()

# ------------------------------------------------------------------------------
# 4. hev-socks5-tunnel (static core without upstream hev-jni.c)
# ------------------------------------------------------------------------------
file(GLOB_RECURSE HEV_TUNNEL_SOURCES
    "${HEV_DIR}/src/*.c"
)
list(FILTER HEV_TUNNEL_SOURCES EXCLUDE REGEX "hev-jni\\.c$")
list(FILTER HEV_TUNNEL_SOURCES EXCLUDE REGEX "hev-socks5-session-tcp\\.c$")
list(FILTER HEV_TUNNEL_SOURCES EXCLUDE REGEX "hev-socks5-session-udp\\.c$")
list(FILTER HEV_TUNNEL_SOURCES EXCLUDE REGEX "hev-socks5-tunnel\\.c$")
list(APPEND HEV_TUNNEL_SOURCES
    "${CMAKE_CURRENT_SOURCE_DIR}/hev_overrides/hev-socks5-session-tcp.c"
    "${CMAKE_CURRENT_SOURCE_DIR}/hev_overrides/hev-socks5-session-udp.c"
    "${CMAKE_CURRENT_SOURCE_DIR}/hev_overrides/hev-socks5-tunnel.c"
)

add_library(hev_socks5_tunnel_core STATIC ${HEV_TUNNEL_SOURCES})
target_include_directories(hev_socks5_tunnel_core
    PUBLIC
        "${HEV_DIR}/src"
    PRIVATE
        "${HEV_DIR}/src/misc"
        "${HEV_DIR}/src/core/include"
)
target_compile_definitions(hev_socks5_tunnel_core PRIVATE
    FD_SET_DEFINED
    SOCKLEN_T_DEFINED
    ENABLE_LIBRARY
    COMMIT_ID="d8a32b22"
)
target_compile_options(hev_socks5_tunnel_core PRIVATE
    -fno-stack-clash-protection
    -Wno-unused-parameter
)
if(ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_options(hev_socks5_tunnel_core PRIVATE -mfpu=neon)
endif()
target_link_libraries(hev_socks5_tunnel_core
    PUBLIC
        yaml_static
        lwip_static
        hev_task_system_static
)

# ------------------------------------------------------------------------------
# 5. byedpi / ciadpi (static)
# ------------------------------------------------------------------------------
set(BYEDPI_SOURCES
    "${BYEDPI_DIR}/conev.c"
    "${BYEDPI_DIR}/desync.c"
    "${BYEDPI_DIR}/extend.c"
    "${BYEDPI_DIR}/main.c"
    "${BYEDPI_DIR}/mpool.c"
    "${BYEDPI_DIR}/packets.c"
    "${BYEDPI_DIR}/proxy.c"
)

add_library(byedpi_core STATIC ${BYEDPI_SOURCES})
target_include_directories(byedpi_core
    PUBLIC
        "${BYEDPI_DIR}"
)
target_compile_definitions(byedpi_core PRIVATE
    _DEFAULT_SOURCE
    main=ciadpi_main
)
target_compile_options(byedpi_core PRIVATE
    -Wall
    -Wextra
    -Wno-unused
    -Wno-unused-parameter
    -Wno-sign-compare
)

# ------------------------------------------------------------------------------
# 6. goodtunnel_jni (shared JNI bridge)
# ------------------------------------------------------------------------------
add_library(goodtunnel_jni SHARED
    goodtunnel_jni.c
)

target_include_directories(goodtunnel_jni
    PRIVATE
        "${BYEDPI_DIR}"
        "${HEV_DIR}/src"
)

target_compile_options(goodtunnel_jni PRIVATE
    -Wall
    -Wextra
    -Wno-unused-parameter
)

find_library(LOG_LIB log REQUIRED)
find_library(ANDROID_LIB android REQUIRED)

target_link_libraries(goodtunnel_jni
    PRIVATE
        byedpi_core
        hev_socks5_tunnel_core
        ${LOG_LIB}
        ${ANDROID_LIB}
        m
)

target_link_options(goodtunnel_jni PRIVATE
    -Wl,--wrap=socket
    -Wl,--wrap=listen
    -Wl,--wrap=daemon
    -Wl,--wrap=setsockopt
    -Wl,-z,max-page-size=16384
    -Wl,-z,common-page-size=16384
)
