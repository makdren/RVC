//go:build cgo && android

package main

/*
#cgo android LDFLAGS: -llog
#include <jni.h>
#include <stdlib.h>

static inline const char* jniGetUTF(JNIEnv* env, jstring s) {
    if (env == NULL || s == NULL) return NULL;
    return (*env)->GetStringUTFChars(env, s, NULL);
}

static inline void jniReleaseUTF(JNIEnv* env, jstring s, const char* p) {
    if (env != NULL && s != NULL && p != NULL) {
        (*env)->ReleaseStringUTFChars(env, s, p);
    }
}

static inline jstring jniNewUTF(JNIEnv* env, const char* p) {
    if (env == NULL || p == NULL) return NULL;
    return (*env)->NewStringUTF(env, p);
}
*/
import "C"

import (
	"context"
	"runtime/debug"
	"sync"
	"unsafe"

	"github.com/redstone-md/veil/core/internal/rvcbridge"
)

func init() {
	debug.SetGCPercent(50)
	debug.SetMemoryLimit(64 << 20)
}

var (
	mu         sync.Mutex
	bridges    = map[int64]*rvcbridge.Bridge{}
	nextHandle int64 = 1
	lastErr    string
)

func setLastError(msg string) {
	mu.Lock()
	lastErr = msg
	mu.Unlock()
}

func getStr(env *C.JNIEnv, s C.jstring) string {
	p := C.jniGetUTF(env, s)
	if p == nil {
		return ""
	}
	defer C.jniReleaseUTF(env, s, p)
	return C.GoString(p)
}

func toJString(env *C.JNIEnv, s string) C.jstring {
	cs := C.CString(s)
	defer C.free(unsafe.Pointer(cs))
	return C.jniNewUTF(env, cs)
}

//export Java_app_rvc_engine_VeilNative_nativeStart
func Java_app_rvc_engine_VeilNative_nativeStart(
	env *C.JNIEnv,
	cls C.jclass,
	link C.jstring,
	nodeId C.jstring,
	deviceId C.jstring,
	deviceName C.jstring,
	user C.jstring,
	pass C.jstring,
) C.jlong {
	setLastError("")
	b, err := rvcbridge.Start(rvcbridge.Config{
		Link:         getStr(env, link),
		NodeID:       getStr(env, nodeId),
		DeviceID:     getStr(env, deviceId),
		DeviceName:   getStr(env, deviceName),
		AuthUser:     getStr(env, user),
		AuthPass:     getStr(env, pass),
		MobileLimits: true,
	})
	if err != nil {
		setLastError(err.Error())
		return -1
	}
	mu.Lock()
	h := nextHandle
	nextHandle++
	bridges[h] = b
	mu.Unlock()
	return C.jlong(h)
}

//export Java_app_rvc_engine_VeilNative_nativePort
func Java_app_rvc_engine_VeilNative_nativePort(env *C.JNIEnv, cls C.jclass, handle C.jlong) C.jint {
	mu.Lock()
	b := bridges[int64(handle)]
	mu.Unlock()
	if b == nil {
		return -1
	}
	return C.jint(b.Port())
}

//export Java_app_rvc_engine_VeilNative_nativeStop
func Java_app_rvc_engine_VeilNative_nativeStop(env *C.JNIEnv, cls C.jclass, handle C.jlong) {
	mu.Lock()
	b := bridges[int64(handle)]
	delete(bridges, int64(handle))
	empty := len(bridges) == 0
	mu.Unlock()
	if b != nil {
		b.Stop()
		if empty {
			debug.FreeOSMemory()
		}
	}
}

//export Java_app_rvc_engine_VeilNative_nativeStopAll
func Java_app_rvc_engine_VeilNative_nativeStopAll(env *C.JNIEnv, cls C.jclass) {
	mu.Lock()
	all := make([]*rvcbridge.Bridge, 0, len(bridges))
	for h, b := range bridges {
		all = append(all, b)
		delete(bridges, h)
	}
	mu.Unlock()
	for _, b := range all {
		b.Stop()
	}
	if len(all) > 0 {
		debug.FreeOSMemory()
	}
}

//export Java_app_rvc_engine_VeilNative_nativeDelay
func Java_app_rvc_engine_VeilNative_nativeDelay(
	env *C.JNIEnv,
	cls C.jclass,
	link C.jstring,
	nodeId C.jstring,
	deviceId C.jstring,
	deviceName C.jstring,
	url C.jstring,
) C.jlong {
	ms, err := rvcbridge.MeasureDelay(context.Background(), rvcbridge.Config{
		Link:       getStr(env, link),
		NodeID:     getStr(env, nodeId),
		DeviceID:   getStr(env, deviceId),
		DeviceName: getStr(env, deviceName),
	}, getStr(env, url))
	if err != nil {
		setLastError(err.Error())
		return -1
	}
	return C.jlong(ms)
}

//export Java_app_rvc_engine_VeilNative_nativeStatus
func Java_app_rvc_engine_VeilNative_nativeStatus(env *C.JNIEnv, cls C.jclass, handle C.jlong) C.jstring {
	mu.Lock()
	b := bridges[int64(handle)]
	mu.Unlock()
	if b == nil {
		return toJString(env, `{"running":false}`)
	}
	return toJString(env, b.StatusJSON())
}

//export Java_app_rvc_engine_VeilNative_nativeLastError
func Java_app_rvc_engine_VeilNative_nativeLastError(env *C.JNIEnv, cls C.jclass) C.jstring {
	mu.Lock()
	msg := lastErr
	mu.Unlock()
	return toJString(env, msg)
}

//export Java_app_rvc_engine_VeilNative_nativeVersion
func Java_app_rvc_engine_VeilNative_nativeVersion(env *C.JNIEnv, cls C.jclass) C.jstring {
	return toJString(env, rvcbridge.Version())
}

func main() {}
