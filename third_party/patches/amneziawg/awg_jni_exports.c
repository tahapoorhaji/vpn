#include <jni.h>
#include <stdlib.h>

extern int vegaAwgTurnOn(const char* ifName, int tunFd, const char* settings);
extern void vegaAwgTurnOff(int handle);
extern int vegaAwgGetSocketV4(int handle);
extern int vegaAwgGetSocketV6(int handle);
extern char* vegaAwgGetConfig(int handle);
extern char* vegaAwgVersion(void);
extern void vegaAwgFreeString(char* s);

JNIEXPORT jint JNICALL
Java_com_vegavpn_engine_amneziawg_AwgNativeBridge_awgTurnOn(
    JNIEnv* env, jobject thiz, jstring ifName, jint tunFd, jstring settings) {
    (void)thiz;
    const char* nameStr = (*env)->GetStringUTFChars(env, ifName, NULL);
    const char* cfgStr = (*env)->GetStringUTFChars(env, settings, NULL);
    int res = vegaAwgTurnOn(nameStr, (int)tunFd, cfgStr);
    (*env)->ReleaseStringUTFChars(env, ifName, nameStr);
    (*env)->ReleaseStringUTFChars(env, settings, cfgStr);
    return (jint)res;
}

JNIEXPORT void JNICALL
Java_com_vegavpn_engine_amneziawg_AwgNativeBridge_awgTurnOff(
    JNIEnv* env, jobject thiz, jint handle) {
    (void)env;
    (void)thiz;
    vegaAwgTurnOff((int)handle);
}

JNIEXPORT jint JNICALL
Java_com_vegavpn_engine_amneziawg_AwgNativeBridge_awgGetSocketV4(
    JNIEnv* env, jobject thiz, jint handle) {
    (void)env;
    (void)thiz;
    return (jint)vegaAwgGetSocketV4((int)handle);
}

JNIEXPORT jint JNICALL
Java_com_vegavpn_engine_amneziawg_AwgNativeBridge_awgGetSocketV6(
    JNIEnv* env, jobject thiz, jint handle) {
    (void)env;
    (void)thiz;
    return (jint)vegaAwgGetSocketV6((int)handle);
}

JNIEXPORT jstring JNICALL
Java_com_vegavpn_engine_amneziawg_AwgNativeBridge_awgGetConfig(
    JNIEnv* env, jobject thiz, jint handle) {
    (void)thiz;
    char* cfg = vegaAwgGetConfig((int)handle);
    if (cfg == NULL) return NULL;
    jstring ret = (*env)->NewStringUTF(env, cfg);
    vegaAwgFreeString(cfg);
    return ret;
}

JNIEXPORT jstring JNICALL
Java_com_vegavpn_engine_amneziawg_AwgNativeBridge_awgVersion(
    JNIEnv* env, jobject thiz) {
    (void)thiz;
    char* v = vegaAwgVersion();
    jstring ret = (*env)->NewStringUTF(env, v);
    vegaAwgFreeString(v);
    return ret;
}
