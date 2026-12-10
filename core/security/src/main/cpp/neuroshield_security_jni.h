#pragma once

#include <jni.h>
#include <cstdint>
#include <cstddef>

#ifdef __cplusplus
extern "C" {
#endif

/**
 * Bitwise flags representing detected security threats.
 * Matches SDD Section 4.3 specification.
 */
enum SecurityThreatMask : uint32_t {
    THREAT_NONE             = 0,
    THREAT_FRIDA_MAPS       = 1 << 0,
    THREAT_FRIDA_PORT       = 1 << 1,
    THREAT_XPOSED_INJECTED  = 1 << 2,
    THREAT_MAGISK_MOUNT     = 1 << 3,
    THREAT_MEMORY_HOOKED    = 1 << 4
};

/**
 * Low-level POSIX /proc/self/maps and /proc/self/status scanner.
 * Uses zero-allocation stack buffers (char[2048]) to evade libc hooks.
 */
int scan_proc_maps_for_threats();
int scan_proc_status_for_threats();

/**
 * Detects inline hook trampolines in native library symbols.
 */
bool detect_inline_hook(const char* lib_name, const char* sym_name);

/**
 * Overwrites memory with zeros using compiler barrier preventing dead-code elimination.
 */
void secure_zero_memory(volatile void* target, size_t size_bytes);

/*
 * JNI Exported Functions
 */

JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeScanMemoryMaps(
    JNIEnv* env,
    jobject thiz
);

JNIEXPORT jboolean JNICALL
Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeDetectInlineHooks(
    JNIEnv* env,
    jobject thiz,
    jstring library_name,
    jstring symbol_name
);

JNIEXPORT void JNICALL
Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeZeroizeDirectBuffer(
    JNIEnv* env,
    jobject thiz,
    jobject direct_buffer,
    jlong size_bytes
);

#ifdef __cplusplus
}
#endif
