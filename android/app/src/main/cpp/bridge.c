#include <jni.h>
#include <stdlib.h>
#include "droid.h"

#define ANSWER_CAP (8u << 20)

JNIEXPORT jbyteArray JNICALL Java_com_kaze_app_engine_Native_ask(JNIEnv *env, jobject self, jbyteArray question) {
    (void)self;
    jsize len = (*env)->GetArrayLength(env, question);
    jbyte *in = (*env)->GetByteArrayElements(env, question, NULL);
    uint8_t *out = malloc(ANSWER_CAP);
    jbyteArray answer = NULL;
    if (in && out) {
        uint32_t made = bt_ask((const uint8_t *)in, (size_t)len, out, ANSWER_CAP);
        if (made > 0 && made <= ANSWER_CAP) {
            answer = (*env)->NewByteArray(env, (jsize)made);
            if (answer) (*env)->SetByteArrayRegion(env, answer, 0, (jsize)made, (const jbyte *)out);
        }
    }
    free(out);
    if (in) (*env)->ReleaseByteArrayElements(env, question, in, JNI_ABORT);
    return answer;
}
