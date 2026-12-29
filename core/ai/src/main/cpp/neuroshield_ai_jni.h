#pragma once

#include <jni.h>
#include <cstdint>

#ifdef __cplusplus
extern "C" {
#endif

/** Status codes returned to NativeAiBridge. */
enum NativeAiStatusCode : int32_t {
    AI_SUCCESS = 0,
    AI_ERR_NULL_BUFFER = -1,
    AI_ERR_INVALID_CAPACITY = -2,
    AI_ERR_INVALID_ARGUMENT = -3
};

/**
 * Samples a camera frame into the 128x128x3 float32 input tensor of the face detector: upright,
 * letterboxed, RGB in [-1, 1]. The frame planes are read in place through GetDirectBufferAddress.
 *
 * plane1 and plane2 are the U and V planes of a YUV_420_888 frame, or both null for RGBA_8888.
 */
JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativePreprocess(
    JNIEnv* env,
    jobject thiz,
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
);

#ifdef __cplusplus
}
#endif
