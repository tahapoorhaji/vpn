cmake_minimum_required(VERSION 3.22.1)
project(vega_openvpn3 LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Mandatory 16 KB ELF page-size alignment + size-optimized dead-code stripping
# (llvm-strip --strip-unneeded runs post-link in CI before 16 KB ELF verification)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_C_FLAGS_RELEASE "${CMAKE_C_FLAGS_RELEASE} -Os -fvisibility=hidden -ffunction-sections -fdata-sections")
set(CMAKE_CXX_FLAGS_RELEASE "${CMAKE_CXX_FLAGS_RELEASE} -Os -fvisibility=hidden -fvisibility-inlines-hidden -ffunction-sections -fdata-sections")
add_link_options(-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 -Wl,--gc-sections)

set(TP_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party)
set(OVPN3_DIR ${TP_DIR}/openvpn3)
set(MBEDTLS_DIR ${TP_DIR}/mbedtls)
set(LZ4_DIR ${TP_DIR}/lz4)
set(ASIO_DIR ${TP_DIR}/asio/asio/include)

# Build Mbed TLS 3.6.x static libs (bundled framework submodule required)
set(ENABLE_TESTING OFF CACHE BOOL "" FORCE)
set(ENABLE_PROGRAMS OFF CACHE BOOL "" FORCE)
set(USE_SHARED_MBEDTLS_LIBRARY OFF CACHE BOOL "" FORCE)
set(DISABLE_PACKAGE_CONFIG_AND_INSTALL ON CACHE BOOL "" FORCE)
add_subdirectory(${MBEDTLS_DIR} ${CMAKE_CURRENT_BINARY_DIR}/mbedtls EXCLUDE_FROM_ALL)

# Build LZ4 static library
add_library(vega_lz4 STATIC
    ${LZ4_DIR}/lib/lz4.c
    ${LZ4_DIR}/lib/lz4hc.c
)
target_include_directories(vega_lz4 PUBLIC ${LZ4_DIR}/lib)

# Build OpenVPN 3 Core + custom JNI bridge (VegaOpenVpnClient)
add_library(vega_openvpn3 SHARED
    vega_openvpn3_jni.cpp
    ${OVPN3_DIR}/client/ovpncli.cpp
    ${OVPN3_DIR}/openvpn/crypto/data_epoch.cpp
)

target_include_directories(vega_openvpn3 PRIVATE
    ${OVPN3_DIR}
    ${OVPN3_DIR}/client
    ${ASIO_DIR}
    ${MBEDTLS_DIR}/include
    ${LZ4_DIR}/lib
)

target_compile_definitions(vega_openvpn3 PRIVATE
    ASIO_STANDALONE
    USE_ASIO
    USE_MBEDTLS
    HAVE_LZ4
    _REENTRANT
)

target_link_libraries(vega_openvpn3
    mbedtls
    mbedx509
    mbedcrypto
    vega_lz4
    log
    android
)
