// SPDX-License-Identifier: GPL-3.0-or-later
#include <jni.h>
#include <stdint.h>
#include "lame.h"

#define FN(name) Java_com_ArtApps_ArtShout_Lame_##name

JNIEXPORT jlong JNICALL FN(open)(JNIEnv *env, jobject self, jint rate, jint kbps) {
    lame_t l = lame_init();
    if (!l) return 0;
    lame_set_in_samplerate(l, rate);
    lame_set_out_samplerate(l, rate);
    lame_set_num_channels(l, 1);
    lame_set_mode(l, MONO);
    lame_set_brate(l, kbps);
    lame_set_quality(l, 5);
    lame_set_bWriteVbrTag(l, 0);
    if (lame_init_params(l) < 0) { lame_close(l); return 0; }
    return (jlong)(intptr_t)l;
}

JNIEXPORT jint JNICALL FN(encode)(JNIEnv *env, jobject self, jlong h, jshortArray pcm, jint n, jbyteArray out) {
    jshort *in = (*env)->GetShortArrayElements(env, pcm, 0);
    jbyte *mp3 = (*env)->GetByteArrayElements(env, out, 0);
    int size = lame_encode_buffer((lame_t)(intptr_t)h, in, in, n,
        (unsigned char *)mp3, (*env)->GetArrayLength(env, out));
    (*env)->ReleaseShortArrayElements(env, pcm, in, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, out, mp3, 0);
    return size;
}

JNIEXPORT void JNICALL FN(close)(JNIEnv *env, jobject self, jlong h) {
    lame_close((lame_t)(intptr_t)h);
}
