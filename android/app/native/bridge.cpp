#include <jni.h>
#include "chromaprint.h"
extern "C" JNIEXPORT jlong JNICALL Java_app_lingxi_Prints_create(JNIEnv*,jobject,jint rate,jint channels){
    auto p=chromaprint_new(CHROMAPRINT_ALGORITHM_DEFAULT);
    if(p && chromaprint_start(p,rate,channels)) return reinterpret_cast<jlong>(p);
    if(p)chromaprint_free(p);
    return 0;
}
extern "C" JNIEXPORT jboolean JNICALL Java_app_lingxi_Prints_push(JNIEnv* env,jobject,jlong handle,jshortArray chunk,jint size){
    auto p=reinterpret_cast<ChromaprintContext*>(handle);
    if(!p || size<=0 || size>env->GetArrayLength(chunk))return false;
    auto data=env->GetShortArrayElements(chunk,nullptr);
    if(!data)return false;
    int ok=chromaprint_feed(p,data,size);
    env->ReleaseShortArrayElements(chunk,data,JNI_ABORT);
    return ok!=0;
}
extern "C" JNIEXPORT jstring JNICALL Java_app_lingxi_Prints_finish(JNIEnv* env,jobject,jlong handle){
    auto p=reinterpret_cast<ChromaprintContext*>(handle);
    char *s=nullptr;
    if(!p || !chromaprint_finish(p) || !chromaprint_get_fingerprint(p,&s))return nullptr;
    auto out=env->NewStringUTF(s);
    chromaprint_dealloc(s);
    return out;
}
extern "C" JNIEXPORT void JNICALL Java_app_lingxi_Prints_close(JNIEnv*,jobject,jlong handle){
    if(handle) chromaprint_free(reinterpret_cast<ChromaprintContext*>(handle));
}
