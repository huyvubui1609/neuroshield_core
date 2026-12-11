#pragma once

#include <jni.h>
#include <cstdint>

#ifdef __cplusplus
extern "C" {
#endif

/**
 * Native status codes returned by neuroshield_ai JNI bridge.
 * Mirrors SDD Section 4.2 specification.
 */
enum NativeAiStatusCode : int32_t {
    AI_SUCCESS = 0,
    AI_ERR_NULL_BUFFER = -1,
    AI_ERR_INVALID_CAPACITY = -2,
    AI_ERR_ACCELERATOR_INIT_FAILED = -3,
    AI_ERR_EXECUTION_FAILURE = -4,
    AI_ERR_MODEL_NOT_READY = -5
};

JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeInit(
    JNIEnv* env,
    jobject thiz,
    jint accelerator_id,
    jint num_threads,
    jboolean enable_fp16
);

JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeExecuteLiveness(
    JNIEnv* env,
    jobject thiz,
    jobject direct_buffer,
    jint width,
    jint height,
    jint pixel_format,
    jfloatArray out_scores_and_bbox // [0: liveness_score, 1: left, 2: top, 3: right, 4: bottom, 5: latency_ms]
);

JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeExecuteDocBoundary(
    JNIEnv* env,
    jobject thiz,
    jobject direct_buffer,
    jint width,
    jint height,
    jfloatArray out_corners // [0..7: x0,y0, x1,y1, x2,y2, x3,y3, 8: confidence, 9: latency_ms]
);

JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeRelease(
    JNIEnv* env,
    jobject thiz
);

#ifdef __cplusplus
}
#endif
