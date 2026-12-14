# ============================================================
# archive7z native build: 7-Zip 26.06 + JNI wrapper -> lib7zjni.so
# ============================================================
#
# Mirrors upstream CPP/7zip/Bundles/Format7zF (the full 7z.dll / 7z.so
# build: every archive format + every codec, incl. RAR1-5, AES, split).
# Flags are taken from CPP/7zip/7zip_gcc.mak and Format7zF/makefile.gcc.
#
# Differences from upstream gcc build (all intentional):
#   1. x86 asm files are replaced by their C versions
#      (7zCrcOpt, AesOpt, LzFindOpt, Sha1Opt, Sha256Opt, Sort, XzCrc64Opt).
#   2. LzmaDecOpt uses Asm/arm64/LzmaDecOpt.S (public domain, includes
#      7zAsm.S from the same folder) instead of the x86 .asm.
#   3. -Werror -Wall -Wextra dropped: a new NDK warning must never break
#      the app build. Upstream code is not edited.
#   4. Multithreading stays ON (no Z7_ST); CPU affinity is auto-disabled
#      under __ANDROID__ by C/Threads.h, no patch needed.
#
# The source list lives in sources.txt (one path per line, relative to
# 7zip/). It is committed with the module so the build is reproducible
# and the LGPL source-availability duty is met. Lines starting with # are
# comments. Plan: build everything first, trim unused formats only after
# every format test (zip/7z/RAR4/RAR5/.7z.001/.part1.rar/.zip.001/password)
# passes.

cmake_minimum_required(VERSION 3.22.1)
project(archive7z C CXX ASM)

set(SZ_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/7zip")

# ---- upstream source list -------------------------------------------------
file(STRINGS "${CMAKE_CURRENT_SOURCE_DIR}/sources.txt" SZ_LIST)
set(SZ_SOURCES "")
foreach(line IN LISTS SZ_LIST)
    string(STRIP "${line}" line)
    if(line STREQUAL "" OR line MATCHES "^#")
        continue()
    endif()
    set(path "${SZ_ROOT}/${line}")
    if(NOT EXISTS "${path}")
        message(FATAL_ERROR "archive7z: source listed in sources.txt is missing: ${line}")
    endif()
    list(APPEND SZ_SOURCES "${path}")
endforeach()
list(LENGTH SZ_SOURCES SZ_COUNT)
message(STATUS "archive7z: ${SZ_COUNT} upstream 7-Zip sources")

# ---- our JNI wrapper (everything under jni/) ------------------------------
file(GLOB JNI_SOURCES CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/jni/*.cpp")

add_library(7zjni SHARED ${SZ_SOURCES} ${JNI_SOURCES})

target_include_directories(7zjni PRIVATE
    "${SZ_ROOT}/C"
    "${SZ_ROOT}/CPP"
    "${SZ_ROOT}/Asm/arm64"
    "${CMAKE_CURRENT_SOURCE_DIR}/jni"
)

# ---- definitions (7zip_gcc.mak + Format7zF/makefile.gcc) -------------------
target_compile_definitions(7zjni PRIVATE
    NDEBUG
    _REENTRANT
    _FILE_OFFSET_BITS=64
    _LARGEFILE_SOURCE
    # Same as upstream 7z.so. With no SetCodecs() call the handlers simply
    # fall back to the statically registered codecs (CodecExports.cpp).
    Z7_EXTERNAL_CODECS
)

# Upstream sets this ONLY for LzmaDec.c, enabling the arm64 asm fast path
# implemented in Asm/arm64/LzmaDecOpt.S.
set_source_files_properties("${SZ_ROOT}/C/LzmaDec.c"
    PROPERTIES COMPILE_DEFINITIONS "Z7_LZMA_DEC_OPT")

# ---- compiler options ------------------------------------------------------
target_compile_options(7zjni PRIVATE
    -O2
    -fvisibility=hidden
    # Silence upstream noise; we never edit upstream files to fix warnings.
    -Wno-unused-parameter
    -Wno-deprecated-declarations
    -Wno-unknown-pragmas
    $<$<COMPILE_LANGUAGE:CXX>:-fexceptions -frtti -Wno-deprecated-dynamic-exception-spec -Wno-register>
)

# ---- link ------------------------------------------------------------------
find_library(log-lib log)
target_link_libraries(7zjni PRIVATE ${log-lib})
target_link_options(7zjni PRIVATE
    # Keep static libc++ symbols private so they can never clash with
    # another libc++ loaded by :engine in the same process.
    "-Wl,--exclude-libs,ALL"
    # 16 KB page devices (Android 15+). NDK r28 default, stated explicitly.
    "-Wl,-z,max-page-size=16384"
    "-Wl,--gc-sections"
)