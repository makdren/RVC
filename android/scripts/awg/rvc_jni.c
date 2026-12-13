#include <jni.h>
#include <stdint.h>

extern int rvcReadStats(int handle, int64_t *values);

JNIEXPORT jboolean JNICALL
Java_org_amnezia_awg_GoBackend_awgReadStats(JNIEnv *env, jclass cls, jint handle, jlongArray result)
{
    if (!result || (*env)->GetArrayLength(env, result) < 3)
        return JNI_FALSE;

    int64_t counters[3];
    if (!rvcReadStats(handle, counters))
        return JNI_FALSE;

    const jlong values[] = { counters[0], counters[1], counters[2] };
    (*env)->SetLongArrayRegion(env, result, 0, 3, values);
    return JNI_TRUE;
}
