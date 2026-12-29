#include "neuroshield_ai_jni.h"

#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <cstring>

#if defined(__ARM_NEON) || defined(__ARM_NEON__)
#include <arm_neon.h>
#define NS_HAS_ARM_NEON 1
#else
#define NS_HAS_ARM_NEON 0
#endif

namespace {

constexpr int32_t kTensorSize = 128;
constexpr int32_t kChannels = 3;
constexpr size_t kTensorBytes = static_cast<size_t>(kTensorSize) * kTensorSize * kChannels * sizeof(float);
constexpr int32_t kMaxDimension = 16384;

/** Zeroes a buffer in a way the optimizer cannot drop. */
inline void secure_zero_memory(volatile void* target, size_t size_bytes) {
#if defined(__ANDROID_API__) && (__ANDROID_API__ >= 28)
    explicit_bzero(const_cast<void*>(target), size_bytes);
#else
    volatile uint8_t* p = static_cast<volatile uint8_t*>(target);
    while (size_bytes--) {
        *p++ = 0;
    }
    __asm__ __volatile__("" : : "r"(target) : "memory");
#endif
}

inline float normalize(float channel) {
    return std::min(std::max(channel, 0.0f), 255.0f) * (1.0f / 127.5f) - 1.0f;
}

#if NS_HAS_ARM_NEON
inline float32x4_t widen(uint16x8_t v, int half) {
    return vcvtq_f32_u32(vmovl_u16(half ? vget_high_u16(v) : vget_low_u16(v)));
}

inline float32x4_t normalize_q(float32x4_t channel) {
    const float32x4_t clamped = vminq_f32(vmaxq_f32(channel, vdupq_n_f32(0.0f)), vdupq_n_f32(255.0f));
    return vsubq_f32(vmulq_n_f32(clamped, 1.0f / 127.5f), vdupq_n_f32(1.0f));
}
#endif

/** Converts a row of full-range BT.601 YUV samples to interleaved RGB floats in [-1, 1]. */
void yuv_row_to_tensor(const uint8_t* y, const uint8_t* u, const uint8_t* v, float* dst, int32_t count) {
    int32_t i = 0;
#if NS_HAS_ARM_NEON
    const float32x4_t bias = vdupq_n_f32(128.0f);
    for (; i + 8 <= count; i += 8) {
        const uint16x8_t y16 = vmovl_u8(vld1_u8(y + i));
        const uint16x8_t u16 = vmovl_u8(vld1_u8(u + i));
        const uint16x8_t v16 = vmovl_u8(vld1_u8(v + i));
        for (int half = 0; half < 2; ++half) {
            const float32x4_t luma = widen(y16, half);
            const float32x4_t cb = vsubq_f32(widen(u16, half), bias);
            const float32x4_t cr = vsubq_f32(widen(v16, half), bias);
            float32x4x3_t rgb;
            rgb.val[0] = normalize_q(vaddq_f32(luma, vmulq_n_f32(cr, 1.402f)));
            rgb.val[1] = normalize_q(vsubq_f32(vsubq_f32(luma, vmulq_n_f32(cb, 0.344136f)), vmulq_n_f32(cr, 0.714136f)));
            rgb.val[2] = normalize_q(vaddq_f32(luma, vmulq_n_f32(cb, 1.772f)));
            vst3q_f32(dst + (i + half * 4) * kChannels, rgb);
        }
    }
#endif
    for (; i < count; ++i) {
        const float luma = static_cast<float>(y[i]);
        const float cb = static_cast<float>(u[i]) - 128.0f;
        const float cr = static_cast<float>(v[i]) - 128.0f;
        dst[i * kChannels + 0] = normalize(luma + 1.402f * cr);
        dst[i * kChannels + 1] = normalize(luma - 0.344136f * cb - 0.714136f * cr);
        dst[i * kChannels + 2] = normalize(luma + 1.772f * cb);
    }
}

/** Converts a row of R, G and B bytes to interleaved RGB floats in [-1, 1]. */
void rgb_row_to_tensor(const uint8_t* r, const uint8_t* g, const uint8_t* b, float* dst, int32_t count) {
    int32_t i = 0;
#if NS_HAS_ARM_NEON
    for (; i + 8 <= count; i += 8) {
        const uint16x8_t r16 = vmovl_u8(vld1_u8(r + i));
        const uint16x8_t g16 = vmovl_u8(vld1_u8(g + i));
        const uint16x8_t b16 = vmovl_u8(vld1_u8(b + i));
        for (int half = 0; half < 2; ++half) {
            float32x4x3_t rgb;
            rgb.val[0] = normalize_q(widen(r16, half));
            rgb.val[1] = normalize_q(widen(g16, half));
            rgb.val[2] = normalize_q(widen(b16, half));
            vst3q_f32(dst + (i + half * 4) * kChannels, rgb);
        }
    }
#endif
    for (; i < count; ++i) {
        dst[i * kChannels + 0] = normalize(static_cast<float>(r[i]));
        dst[i * kChannels + 1] = normalize(static_cast<float>(g[i]));
        dst[i * kChannels + 2] = normalize(static_cast<float>(b[i]));
    }
}

/**
 * Source index along one upright axis for each of the 128 tensor columns or rows; -1 is letterbox
 * padding. Integer math, so FramePreprocessor.kt computes the identical table.
 */
void build_axis(int32_t upright_length, int32_t longest, int32_t* out) {
    for (int32_t d = 0; d < kTensorSize; ++d) {
        const int64_t numerator = static_cast<int64_t>(2 * d + 1) * longest
            - static_cast<int64_t>(kTensorSize) * (longest - upright_length);
        const int64_t index = numerator >= 0 ? numerator / (2 * kTensorSize) : -1;
        out[d] = (index >= 0 && index < upright_length) ? static_cast<int32_t>(index) : -1;
    }
}

struct FrameView {
    const uint8_t* plane0;
    const uint8_t* plane1; // null for RGBA
    const uint8_t* plane2;
    int32_t width;
    int32_t height;
    size_t row_stride;
    size_t chroma_row_stride;
    size_t chroma_pixel_stride;
    int32_t rotation;
};

// shortcut: nearest-neighbour sampling, switch to area averaging if small faces are missed on large frames
void preprocess(const FrameView& frame, float* dst) {
    const bool swapped = frame.rotation == 90 || frame.rotation == 270;
    const int32_t upright_width = swapped ? frame.height : frame.width;
    const int32_t upright_height = swapped ? frame.width : frame.height;
    const int32_t longest = std::max(upright_width, upright_height);

    int32_t columns[kTensorSize];
    int32_t rows[kTensorSize];
    build_axis(upright_width, longest, columns);
    build_axis(upright_height, longest, rows);

    const bool is_yuv = frame.plane1 != nullptr;
    const uint8_t padding_chroma = is_yuv ? 128 : 0; // black in either colour space
    uint8_t c0[kTensorSize];
    uint8_t c1[kTensorSize];
    uint8_t c2[kTensorSize];

    for (int32_t dy = 0; dy < kTensorSize; ++dy) {
        const int32_t uy = rows[dy];
        for (int32_t dx = 0; dx < kTensorSize; ++dx) {
            const int32_t ux = columns[dx];
            if (ux < 0 || uy < 0) {
                c0[dx] = 0;
                c1[dx] = padding_chroma;
                c2[dx] = padding_chroma;
                continue;
            }
            size_t sx;
            size_t sy;
            switch (frame.rotation) {
                case 90:
                    sx = static_cast<size_t>(uy);
                    sy = static_cast<size_t>(frame.height - 1 - ux);
                    break;
                case 180:
                    sx = static_cast<size_t>(frame.width - 1 - ux);
                    sy = static_cast<size_t>(frame.height - 1 - uy);
                    break;
                case 270:
                    sx = static_cast<size_t>(frame.width - 1 - uy);
                    sy = static_cast<size_t>(ux);
                    break;
                default:
                    sx = static_cast<size_t>(ux);
                    sy = static_cast<size_t>(uy);
                    break;
            }
            if (is_yuv) {
                const size_t chroma = (sy / 2) * frame.chroma_row_stride + (sx / 2) * frame.chroma_pixel_stride;
                c0[dx] = frame.plane0[sy * frame.row_stride + sx];
                c1[dx] = frame.plane1[chroma];
                c2[dx] = frame.plane2[chroma];
            } else {
                const uint8_t* pixel = frame.plane0 + sy * frame.row_stride + sx * 4;
                c0[dx] = pixel[0];
                c1[dx] = pixel[1];
                c2[dx] = pixel[2];
            }
        }
        float* out = dst + static_cast<size_t>(dy) * kTensorSize * kChannels;
        if (is_yuv) {
            yuv_row_to_tensor(c0, c1, c2, out, kTensorSize);
        } else {
            rgb_row_to_tensor(c0, c1, c2, out, kTensorSize);
        }
    }

    // The row buffers held camera pixels.
    secure_zero_memory(c0, sizeof(c0));
    secure_zero_memory(c1, sizeof(c1));
    secure_zero_memory(c2, sizeof(c2));
}

/** Address of a direct buffer that holds at least min_bytes, or null. */
const uint8_t* plane_address(JNIEnv* env, jobject buffer, uint64_t min_bytes, jint* status) {
    void* address = env->GetDirectBufferAddress(buffer);
    if (address == nullptr) {
        *status = AI_ERR_NULL_BUFFER;
        return nullptr;
    }
    const jlong capacity = env->GetDirectBufferCapacity(buffer);
    if (capacity < 0 || static_cast<uint64_t>(capacity) < min_bytes) {
        *status = AI_ERR_INVALID_CAPACITY;
        return nullptr;
    }
    return static_cast<const uint8_t*>(address);
}

} // namespace

extern "C" {

JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativePreprocess(
    JNIEnv* env,
    jobject /* thiz */,
    jobject plane0,
    jobject plane1,
    jobject plane2,
    jint width,
    jint height,
    jint row_stride,
    jint chroma_row_stride,
    jint chroma_pixel_stride,
    jint rotation_degrees,
    jobject dst_tensor
) {
    if (plane0 == nullptr || dst_tensor == nullptr || (plane1 == nullptr) != (plane2 == nullptr)) {
        return AI_ERR_NULL_BUFFER;
    }
    const bool is_yuv = plane1 != nullptr;
    const bool rotation_ok = rotation_degrees == 0 || rotation_degrees == 90
        || rotation_degrees == 180 || rotation_degrees == 270;
    if (width <= 0 || height <= 0 || width > kMaxDimension || height > kMaxDimension || !rotation_ok) {
        return AI_ERR_INVALID_ARGUMENT;
    }
    const int32_t chroma_width = (width + 1) / 2;
    const int32_t chroma_height = (height + 1) / 2;
    const int32_t bytes_per_pixel = is_yuv ? 1 : 4;
    if (row_stride < width * bytes_per_pixel) {
        return AI_ERR_INVALID_ARGUMENT;
    }
    if (is_yuv && (chroma_pixel_stride < 1
            || static_cast<int64_t>(chroma_row_stride) < static_cast<int64_t>(chroma_width - 1) * chroma_pixel_stride + 1)) {
        return AI_ERR_INVALID_ARGUMENT;
    }

    // Every index preprocess() reads is below these sizes.
    const uint64_t plane0_bytes = static_cast<uint64_t>(height - 1) * row_stride
        + static_cast<uint64_t>(width) * bytes_per_pixel;
    const uint64_t chroma_bytes = static_cast<uint64_t>(chroma_height - 1) * chroma_row_stride
        + static_cast<uint64_t>(chroma_width - 1) * chroma_pixel_stride + 1;

    jint status = AI_SUCCESS;
    FrameView frame{};
    frame.plane0 = plane_address(env, plane0, plane0_bytes, &status);
    if (is_yuv && status == AI_SUCCESS) {
        frame.plane1 = plane_address(env, plane1, chroma_bytes, &status);
    }
    if (is_yuv && status == AI_SUCCESS) {
        frame.plane2 = plane_address(env, plane2, chroma_bytes, &status);
    }
    const uint8_t* dst = status == AI_SUCCESS ? plane_address(env, dst_tensor, kTensorBytes, &status) : nullptr;
    if (status != AI_SUCCESS) {
        return status;
    }
    if (reinterpret_cast<uintptr_t>(dst) % alignof(float) != 0) {
        return AI_ERR_INVALID_ARGUMENT;
    }

    frame.width = width;
    frame.height = height;
    frame.row_stride = static_cast<size_t>(row_stride);
    frame.chroma_row_stride = static_cast<size_t>(chroma_row_stride);
    frame.chroma_pixel_stride = static_cast<size_t>(chroma_pixel_stride);
    frame.rotation = rotation_degrees;

    preprocess(frame, reinterpret_cast<float*>(const_cast<uint8_t*>(dst)));
    return AI_SUCCESS;
}

} // extern "C"
