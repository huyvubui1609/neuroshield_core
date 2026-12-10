#include "neuroshield_security_jni.h"

#include <android/log.h>
#include <fcntl.h>
#include <unistd.h>
#include <dlfcn.h>
#include <cstring>
#include <strings.h>
#include <cstdint>

#define TAG "NeuroShieldSec"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)

/**
 * Reads /proc/self/maps using zero-heap POSIX syscalls with fixed stack buffer.
 * Detects injected Frida, Xposed, Cydia Substrate, Magisk, and memtrack hooks.
 */
int scan_proc_maps_for_threats() {
    int fd = openat(AT_FDCWD, "/proc/self/maps", O_RDONLY | O_CLOEXEC);
    if (fd < 0) {
        // Fallback open if openat is restricted
        fd = open("/proc/self/maps", O_RDONLY | O_CLOEXEC);
        if (fd < 0) {
            return THREAT_NONE;
        }
    }

    char buffer[2048];
    constexpr size_t OVERLAP = 64;
    size_t carry = 0;
    int detected_flags = THREAT_NONE;

    // Target signatures for malicious or instrumentation libraries
    const char* signatures[] = {
        "frida-gadget",
        "frida-agent",
        "libxposed",
        "substrate",
        "magisk",
        "libmemtrack_real.so"
    };
    constexpr int sig_count = 6;

    ssize_t bytes_read = 0;
    while ((bytes_read = read(fd, buffer + carry, sizeof(buffer) - 1 - carry)) > 0) {
        size_t total_bytes = carry + static_cast<size_t>(bytes_read);
        buffer[total_bytes] = '\0';

        for (int i = 0; i < sig_count; ++i) {
            if (strstr(buffer, signatures[i]) != nullptr) {
                if (i <= 1) {
                    detected_flags |= THREAT_FRIDA_MAPS;
                } else if (i <= 3) {
                    detected_flags |= THREAT_XPOSED_INJECTED;
                } else if (i == 4) {
                    detected_flags |= THREAT_MAGISK_MOUNT;
                } else if (i == 5) {
                    detected_flags |= (THREAT_FRIDA_MAPS | THREAT_MEMORY_HOOKED);
                }
            }
        }

        // Retain trailing bytes to ensure signatures spanning buffer edges are detected
        if (total_bytes > OVERLAP) {
            carry = OVERLAP;
            memmove(buffer, buffer + total_bytes - OVERLAP, OVERLAP);
        } else {
            carry = 0;
        }
    }

    close(fd);
    return detected_flags;
}

/**
 * Reads /proc/self/status using zero-heap POSIX syscalls to inspect TracerPid.
 * Flags THREAT_MEMORY_HOOKED if a debugging tracer is attached.
 */
int scan_proc_status_for_threats() {
    int fd = openat(AT_FDCWD, "/proc/self/status", O_RDONLY | O_CLOEXEC);
    if (fd < 0) {
        fd = open("/proc/self/status", O_RDONLY | O_CLOEXEC);
        if (fd < 0) {
            return THREAT_NONE;
        }
    }

    char buffer[1024];
    ssize_t bytes_read = read(fd, buffer, sizeof(buffer) - 1);
    close(fd);

    if (bytes_read <= 0) {
        return THREAT_NONE;
    }
    buffer[bytes_read] = '\0';

    const char* marker = "TracerPid:";
    const char* p = strstr(buffer, marker);
    if (p != nullptr) {
        p += strlen(marker);
        while (*p == ' ' || *p == '\t') {
            p++;
        }
        if (*p > '0' && *p <= '9') {
            return THREAT_MEMORY_HOOKED;
        }
    }

    return THREAT_NONE;
}

/**
 * Checks whether entry instructions of sensitive symbols have been overwritten with branches.
 */
bool detect_inline_hook(const char* lib_name, const char* sym_name) {
    if (lib_name == nullptr || sym_name == nullptr) {
        return false;
    }

    void* handle = dlopen(lib_name, RTLD_NOLOAD);
    bool should_close = false;
    if (handle == nullptr) {
        handle = dlopen(lib_name, RTLD_NOW);
        should_close = true;
    }
    if (handle == nullptr) {
        return false;
    }

    void* sym_addr = dlsym(handle, sym_name);
    if (sym_addr == nullptr) {
        if (should_close) dlclose(handle);
        return false;
    }

    bool hooked = false;

#if defined(__aarch64__)
    const uint32_t* code = reinterpret_cast<const uint32_t*>(sym_addr);
    uint32_t ins0 = code[0];
    uint32_t ins1 = code[1];

    // Unconditional branch B: 0x14000000 (mask 0xFC000000)
    if ((ins0 & 0xFC000000) == 0x14000000) {
        hooked = true;
    }
    // Branch with link BL: 0x94000000 (mask 0xFC000000)
    else if ((ins0 & 0xFC000000) == 0x94000000) {
        hooked = true;
    }
    // Frida / Hook trampoline: LDR X16/X17, #8 followed by BR X16/X17
    else if ((ins0 == 0x58000050 && ins1 == 0xD61F0200) ||
             (ins0 == 0x58000051 && ins1 == 0xD61F0220)) {
        hooked = true;
    }
    // Direct register branch: BR Xn (0xD61F0000 mask 0xFFFFFC1F)
    else if ((ins0 & 0xFFFFFC1F) == 0xD61F0000) {
        hooked = true;
    }
#elif defined(__arm__)
    uintptr_t addr = reinterpret_cast<uintptr_t>(sym_addr);
    if (addr & 1) {
        // Thumb mode
        const uint16_t* thumb = reinterpret_cast<const uint16_t*>(addr & ~1);
        uint16_t t0 = thumb[0];
        // B.W branch
        if ((t0 & 0xF800) == 0xF000) {
            uint16_t t1 = thumb[1];
            if ((t1 & 0xD000) == 0x9000) {
                hooked = true;
            }
        }
        // LDR.W PC, [PC, ...]
        else if (t0 == 0xF8DF && (thumb[1] & 0xF000) == 0xF000) {
            hooked = true;
        }
    } else {
        // ARM 32-bit mode
        const uint32_t* arm = reinterpret_cast<const uint32_t*>(addr);
        uint32_t ins = arm[0];
        // B or BL opcode
        if ((ins & 0x0E000000) == 0x0A000000) {
            hooked = true;
        }
        // LDR PC, [PC, ...]
        else if ((ins & 0x0FEF0000) == 0x051F0000 || (ins & 0x0FEF0000) == 0x059F0000) {
            hooked = true;
        }
    }
#elif defined(__i386__) || defined(__x86_64__)
    const uint8_t* bytes = reinterpret_cast<const uint8_t*>(sym_addr);
    // JMP rel32 (0xE9) or JMP rel8 (0xEB)
    if (bytes[0] == 0xE9 || bytes[0] == 0xEB) {
        hooked = true;
    }
    // Indirect JMP (0xFF 0x25)
    else if (bytes[0] == 0xFF && bytes[1] == 0x25) {
        hooked = true;
    }
#endif

    if (should_close) {
        dlclose(handle);
    }
    return hooked;
}

/**
 * Explicit memory zeroization with compiler barrier.
 */
void secure_zero_memory(volatile void* target, size_t size_bytes) {
    if (target == nullptr || size_bytes == 0) return;
#if defined(__ANDROID_API__) && (__ANDROID_API__ >= 28)
    explicit_bzero(const_cast<void*>(target), size_bytes);
#else
    volatile uint8_t* p = static_cast<volatile uint8_t*>(target);
    while (size_bytes--) {
        *p++ = 0;
    }
#endif
    __asm__ __volatile__("" : : "r"(target) : "memory");
}

/*
 * JNI Export Implementations
 */

extern "C" {

JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeScanMemoryMaps(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    int maps_threats = scan_proc_maps_for_threats();
    int status_threats = scan_proc_status_for_threats();
    return maps_threats | status_threats;
}

JNIEXPORT jboolean JNICALL
Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeDetectInlineHooks(
    JNIEnv* env,
    jobject /* thiz */,
    jstring library_name,
    jstring symbol_name
) {
    if (library_name == nullptr || symbol_name == nullptr) {
        return JNI_FALSE;
    }

    const char* lib_str = env->GetStringUTFChars(library_name, nullptr);
    const char* sym_str = env->GetStringUTFChars(symbol_name, nullptr);

    jboolean result = JNI_FALSE;
    if (lib_str != nullptr && sym_str != nullptr) {
        result = detect_inline_hook(lib_str, sym_str) ? JNI_TRUE : JNI_FALSE;
    }

    if (lib_str != nullptr) env->ReleaseStringUTFChars(library_name, lib_str);
    if (sym_str != nullptr) env->ReleaseStringUTFChars(symbol_name, sym_str);

    return result;
}

JNIEXPORT void JNICALL
Java_dev_antigravity_neuroshield_core_security_internal_NativeSecurityBridge_nativeZeroizeDirectBuffer(
    JNIEnv* env,
    jobject /* thiz */,
    jobject direct_buffer,
    jlong size_bytes
) {
    if (direct_buffer != nullptr && size_bytes > 0) {
        jlong capacity = env->GetDirectBufferCapacity(direct_buffer);
        if (capacity > 0) {
            jlong clamped_size = (size_bytes > capacity) ? capacity : size_bytes;
            void* address = env->GetDirectBufferAddress(direct_buffer);
            if (address != nullptr) {
                secure_zero_memory(address, static_cast<size_t>(clamped_size));
            }
        }
    }
}

} // extern "C"
