#include <jni.h>
#include <android/log.h>
#include <cstdint>

// shortcut: Phase 1 stub JNI implementation returning AI_SUCCESS, implement full LiteRT/NNAPI/NEON pipeline in Phase 3 (Tasks 3.1-3.5)

#define TAG "NeuroShieldAI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

#ifdef __cplusplus
extern "C" {
#endif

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
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint /* accelerator_id */,
    jint /* num_threads */,
    jboolean /* enable_fp16 */
) {
    LOGI("NativeAiBridge nativeInit invoked");
    return AI_SUCCESS;
}

JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeExecuteLiveness(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jobject direct_buffer,
    jint /* width */,
    jint /* height */,
    jint /* pixel_format */,
    jfloatArray out_scores_and_bbox
) {
    if (direct_buffer == nullptr || out_scores_and_bbox == nullptr) {
        return AI_ERR_NULL_BUFFER;
    }
    return AI_SUCCESS;
}

JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeExecuteDocBoundary(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jobject direct_buffer,
    jint /* width */,
    jint /* height */,
    jfloatArray out_corners
) {
    if (direct_buffer == nullptr || out_corners == nullptr) {
        return AI_ERR_NULL_BUFFER;
    }
    return AI_SUCCESS;
}

JNIEXPORT jint JNICALL
Java_dev_antigravity_neuroshield_core_ai_internal_NativeAiBridge_nativeRelease(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    LOGI("NativeAiBridge nativeRelease invoked");
    return AI_SUCCESS;
}

#ifdef __cplusplus
}
#endif
