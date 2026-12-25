#include <jni.h>

/* Exercise the exact lookup/call used by pinned sherpa-onnx 1.12.30. */
JNIEXPORT jint JNICALL Java_com_k2fsa_sherpa_onnx_CallbackJniProbe_invokeNative(
    JNIEnv *env, jobject self, jobject callback) {
    jclass cls = (*env)->GetObjectClass(env, callback);
    jmethodID invoke = (*env)->GetMethodID(env, cls, "invoke", "([F)Ljava/lang/Integer;");
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        (*env)->DeleteLocalRef(env, cls);
        return -1; /* old invokedynamic callback: missing native descriptor */
    }
    jfloatArray samples = (*env)->NewFloatArray(env, 2);
    jfloat pcm[] = {0.25f, -0.25f};
    (*env)->SetFloatArrayRegion(env, samples, 0, 2, pcm);
    jobject result = (*env)->CallObjectMethod(env, callback, invoke, samples);
    if ((*env)->ExceptionCheck(env)) return -2;
    jclass integer = (*env)->GetObjectClass(env, result);
    jmethodID value = (*env)->GetMethodID(env, integer, "intValue", "()I");
    jint status = (*env)->CallIntMethod(env, result, value);
    if ((*env)->ExceptionCheck(env)) return -3;
    (*env)->DeleteLocalRef(env, integer);
    (*env)->DeleteLocalRef(env, result);
    (*env)->DeleteLocalRef(env, samples);
    (*env)->DeleteLocalRef(env, cls);
    return status;
}
