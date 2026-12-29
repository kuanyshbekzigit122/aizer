#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif
#include <jni.h>
#include <sched.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <android/log.h>
#include <fstream>
#include <string>
#include <vector>

#include "tinyasr.h"
#include "tinylid.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "aizer-jni", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "aizer-jni", __VA_ARGS__)

/**
 * Selects the fastest cluster for tinyasr worker threads:
 * - On phones with >= 2 prime cores (>= 90% max capacity), pins strictly to them.
 * - On 1+3+4 SoCs common in Android 12 (Snapdragon 888/8 Gen 1/778G, Exynos 2100),
 *   avoids stranding execution on 1 single core by allowing the performance cluster
 *   (>= 58% max capacity), capped at 4 threads so little cores are never mixed in.
 */
static int pin_to_big_cores() {
    int cap[CPU_SETSIZE];
    int n = 0;
    int max_cap = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (!f) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max_cap) max_cap = cap[n];
    }

    int prime_count = 0;
    for (int i = 0; i < n; i++) {
        if (max_cap > 0 && cap[i] * 10 >= max_cap * 9) prime_count++;
    }

    // Use >=90% if there are 2+ prime cores; otherwise include the performance cluster (>=58%)
    int threshold_num = (prime_count >= 2) ? 90 : 58;
    cpu_set_t set;
    CPU_ZERO(&set);
    int selected = 0;
    for (int i = 0; i < n; i++) {
        if (max_cap > 0 && cap[i] * 100 >= max_cap * threshold_num) {
            CPU_SET(i, &set);
            selected++;
        }
    }
    if (selected > 0) {
        sched_setaffinity(0, sizeof(set), &set);
    }
    int threads = selected > 4 ? 4 : (selected > 0 ? selected : 1);
    LOGI("CPU cores=%d max_cap=%d prime=%d selected=%d threshold=%d%% threads=%d",
         n, max_cap, prime_count, selected, threshold_num, threads);
    return threads;
}

static bool read_file_bytes(const char *path, std::vector<uint8_t> &out) {
    std::ifstream ifs(path, std::ios::binary | std::ios::ate);
    if (!ifs) return false;
    std::streamsize sz = ifs.tellg();
    if (sz <= 0) return false;
    ifs.seekg(0, std::ios::beg);
    out.resize(static_cast<size_t>(sz));
    return ifs.read(reinterpret_cast<char *>(out.data()), sz).good();
}

extern "C" {

JNIEXPORT jint JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeVersion(JNIEnv *, jclass) {
    return static_cast<jint>(tinyasr_version());
}

JNIEXPORT jint JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativePinBigCores(JNIEnv *, jclass) {
    return static_cast<jint>(pin_to_big_cores());
}

JNIEXPORT jlong JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeLoadModel(
        JNIEnv *env, jclass, jstring asrPathJ, jstring vadPathJ, jint threads) {
    const char *asrPath = env->GetStringUTFChars(asrPathJ, nullptr);
    const char *vadPath = env->GetStringUTFChars(vadPathJ, nullptr);
    char err[512];
    err[0] = '\0';

    tinyasr_models *m = tinyasr_load_file(asrPath, vadPath, err, sizeof(err));
    env->ReleaseStringUTFChars(asrPathJ, asrPath);
    env->ReleaseStringUTFChars(vadPathJ, vadPath);

    if (!m) {
        LOGE("tinyasr_load_file failed: %s", err);
        return 0;
    }
    if (threads > 1) {
        tinyasr_set_threads(m, static_cast<uint32_t>(threads));
    }
    return reinterpret_cast<jlong>(m);
}

JNIEXPORT void JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeFreeModel(JNIEnv *, jclass, jlong handle) {
    if (handle != 0) {
        tinyasr_free(reinterpret_cast<tinyasr_models *>(handle));
    }
}

JNIEXPORT jobjectArray JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeModelLangs(JNIEnv *env, jclass, jlong handle) {
    jclass strCls = env->FindClass("java/lang/String");
    if (handle == 0) return env->NewObjectArray(0, strCls, nullptr);
    auto *m = reinterpret_cast<tinyasr_models *>(handle);
    uint32_t count = tinyasr_lang_count(m);
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(count), strCls, nullptr);
    for (uint32_t i = 0; i < count; i++) {
        const char *code = tinyasr_lang(m, i);
        jstring s = env->NewStringUTF(code ? code : "");
        env->SetObjectArrayElement(arr, static_cast<jsize>(i), s);
        env->DeleteLocalRef(s);
    }
    return arr;
}

JNIEXPORT jlong JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeSessionNew(
        JNIEnv *env, jclass, jlong modelHandle, jstring langJ, jint beam, jint lowCpu) {
    if (modelHandle == 0 || !langJ) return 0;
    auto *m = reinterpret_cast<tinyasr_models *>(modelHandle);
    const char *lang = env->GetStringUTFChars(langJ, nullptr);
    char err[512];
    err[0] = '\0';
    tinyasr_session *s = tinyasr_session_new(
            m, lang, nullptr,
            static_cast<uint32_t>(beam),
            static_cast<int>(lowCpu),
            err, sizeof(err));
    env->ReleaseStringUTFChars(langJ, lang);
    if (!s) {
        LOGE("tinyasr_session_new failed: %s", err);
    }
    return reinterpret_cast<jlong>(s);
}

JNIEXPORT jstring JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeSessionPush(
        JNIEnv *env, jclass, jlong sessionHandle, jfloatArray pcmJ, jint count) {
    if (sessionHandle == 0 || !pcmJ || count <= 0) return env->NewStringUTF("[]");
    auto *s = reinterpret_cast<tinyasr_session *>(sessionHandle);
    jfloat *pcm = env->GetFloatArrayElements(pcmJ, nullptr);
    if (!pcm) return env->NewStringUTF("[]");
    const char *json = tinyasr_session_push(s, pcm, static_cast<size_t>(count));
    env->ReleaseFloatArrayElements(pcmJ, pcm, JNI_ABORT);
    return env->NewStringUTF(json ? json : "[]");
}

JNIEXPORT jstring JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeSessionFinish(JNIEnv *env, jclass, jlong sessionHandle) {
    if (sessionHandle == 0) return env->NewStringUTF("[]");
    auto *s = reinterpret_cast<tinyasr_session *>(sessionHandle);
    const char *json = tinyasr_session_finish(s);
    return env->NewStringUTF(json ? json : "[]");
}

JNIEXPORT void JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeSessionFree(JNIEnv *, jclass, jlong sessionHandle) {
    if (sessionHandle != 0) {
        tinyasr_session_free(reinterpret_cast<tinyasr_session *>(sessionHandle));
    }
}

JNIEXPORT jint JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeSetParaFile(
        JNIEnv *env, jclass, jlong modelHandle, jstring paraPathJ) {
    if (modelHandle == 0 || !paraPathJ) return 0;
    auto *m = reinterpret_cast<tinyasr_models *>(modelHandle);
    const char *paraPath = env->GetStringUTFChars(paraPathJ, nullptr);
    char err[512];
    err[0] = '\0';
    int ok = tinyasr_set_para_file(m, paraPath, err, sizeof(err));
    env->ReleaseStringUTFChars(paraPathJ, paraPath);
    if (!ok) {
        LOGE("tinyasr_set_para_file failed: %s", err);
    }
    return static_cast<jint>(ok);
}

JNIEXPORT jlong JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeFileNew(
        JNIEnv *env, jclass, jlong modelHandle, jstring langJ, jint beam) {
    if (modelHandle == 0 || !langJ) return 0;
    auto *m = reinterpret_cast<tinyasr_models *>(modelHandle);
    const char *lang = env->GetStringUTFChars(langJ, nullptr);
    char err[512];
    err[0] = '\0';
    tinyasr_file *f = tinyasr_file_new(m, lang, static_cast<uint32_t>(beam), err, sizeof(err));
    env->ReleaseStringUTFChars(langJ, lang);
    if (!f) {
        LOGE("tinyasr_file_new failed: %s", err);
    }
    return reinterpret_cast<jlong>(f);
}

JNIEXPORT void JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeFilePush(
        JNIEnv *env, jclass, jlong fileHandle, jfloatArray pcmJ, jint count) {
    if (fileHandle == 0 || !pcmJ || count <= 0) return;
    auto *f = reinterpret_cast<tinyasr_file *>(fileHandle);
    jfloat *pcm = env->GetFloatArrayElements(pcmJ, nullptr);
    if (!pcm) return;
    tinyasr_file_push(f, pcm, static_cast<size_t>(count));
    env->ReleaseFloatArrayElements(pcmJ, pcm, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeFileFinish(JNIEnv *, jclass, jlong fileHandle) {
    if (fileHandle != 0) {
        tinyasr_file_finish(reinterpret_cast<tinyasr_file *>(fileHandle));
    }
}

JNIEXPORT jstring JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeFileNext(JNIEnv *env, jclass, jlong fileHandle) {
    if (fileHandle == 0) return nullptr;
    auto *f = reinterpret_cast<tinyasr_file *>(fileHandle);
    const char *json = tinyasr_file_next(f);
    return json ? env->NewStringUTF(json) : nullptr;
}

JNIEXPORT void JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeFileFree(JNIEnv *, jclass, jlong fileHandle) {
    if (fileHandle != 0) {
        tinyasr_file_free(reinterpret_cast<tinyasr_file *>(fileHandle));
    }
}

JNIEXPORT jlong JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeLidLoad(
        JNIEnv *env, jclass, jstring lidPathJ, jstring vadPathJ, jint threads) {
    const char *lidPath = env->GetStringUTFChars(lidPathJ, nullptr);
    const char *vadPath = vadPathJ ? env->GetStringUTFChars(vadPathJ, nullptr) : nullptr;

    std::vector<uint8_t> lidBytes;
    bool ok = read_file_bytes(lidPath, lidBytes);
    env->ReleaseStringUTFChars(lidPathJ, lidPath);
    if (!ok) {
        if (vadPath) env->ReleaseStringUTFChars(vadPathJ, vadPath);
        LOGE("Failed reading tinylid bytes");
        return 0;
    }

    TinylidModel *lid = tinylid_load(lidBytes.data(), lidBytes.size());
    if (!lid) {
        if (vadPath) env->ReleaseStringUTFChars(vadPathJ, vadPath);
        LOGE("tinylid_load returned NULL");
        return 0;
    }
    if (vadPath) {
        std::vector<uint8_t> vadBytes;
        if (read_file_bytes(vadPath, vadBytes)) {
            tinylid_set_vad(lid, vadBytes.data(), vadBytes.size());
        }
        env->ReleaseStringUTFChars(vadPathJ, vadPath);
    }
    if (threads > 1) {
        tinylid_set_threads(lid, static_cast<uint32_t>(threads));
    }
    return reinterpret_cast<jlong>(lid);
}

JNIEXPORT jstring JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeLidDetect(
        JNIEnv *env, jclass, jlong lidHandle, jfloatArray pcmJ, jint count, jstring candidatesJ) {
    if (lidHandle == 0 || !pcmJ || count < 8000) return env->NewStringUTF("");
    auto *lid = reinterpret_cast<TinylidModel *>(lidHandle);
    const char *candidates = candidatesJ ? env->GetStringUTFChars(candidatesJ, nullptr) : "";
    jfloat *pcm = env->GetFloatArrayElements(pcmJ, nullptr);
    if (!pcm) {
        if (candidatesJ) env->ReleaseStringUTFChars(candidatesJ, candidates);
        return env->NewStringUTF("");
    }
    char lang[32];
    lang[0] = '\0';
    float prob = 0.0f;
    int32_t rc = tinylid_detect(lid, pcm, static_cast<size_t>(count), candidates, lang, sizeof(lang), &prob);
    env->ReleaseFloatArrayElements(pcmJ, pcm, JNI_ABORT);
    if (candidatesJ) env->ReleaseStringUTFChars(candidatesJ, candidates);
    if (rc == 1 && lang[0] != '\0') {
        char out[64];
        snprintf(out, sizeof(out), "%s:%.3f", lang, prob);
        return env->NewStringUTF(out);
    }
    return env->NewStringUTF("");
}

JNIEXPORT void JNICALL
Java_kz_aizer_app_asr_TinyAsrNative_nativeLidFree(JNIEnv *, jclass, jlong lidHandle) {
    if (lidHandle != 0) {
        tinylid_free(reinterpret_cast<TinylidModel *>(lidHandle));
    }
}

} // extern "C"
