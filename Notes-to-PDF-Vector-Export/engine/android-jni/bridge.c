#include <jni.h>
#include <stdint.h>
extern int32_t notes_render_pdf(const char *,const char *,const char *);
JNIEXPORT jint JNICALL Java_hu_notesexport_pdf_NativeRenderer_convertNative(
    JNIEnv *env,jclass cls,jstring input,jstring output,jstring selection) {
    (void)cls;
    if (!input || !output || !selection) return -1;
    const char *i=(*env)->GetStringUTFChars(env,input,0);
    if(!i)return -1;
    const char *o=(*env)->GetStringUTFChars(env,output,0);
    if(!o){(*env)->ReleaseStringUTFChars(env,input,i);return -1;}
    const char *s=(*env)->GetStringUTFChars(env,selection,0);
    jint result=s?notes_render_pdf(i,o,s):-1;
    if(s)(*env)->ReleaseStringUTFChars(env,selection,s);
    (*env)->ReleaseStringUTFChars(env,output,o);
    (*env)->ReleaseStringUTFChars(env,input,i);
    return result;
}

typedef int32_t (*progress_fn)(void *,int32_t,int32_t);
extern int32_t notes_render_checkpointed(const char *,const char *,const char *,const char *,int32_t,void *,progress_fn);
struct callback_context{JNIEnv *env;jobject callback;jmethodID method;};
static int32_t report(void *raw,int32_t done,int32_t total){
    struct callback_context *c=raw;
    jboolean keep=(*c->env)->CallBooleanMethod(c->env,c->callback,c->method,(jint)done,(jint)total);
    if((*c->env)->ExceptionCheck(c->env))return 0;
    return keep?1:0;
}
JNIEXPORT jint JNICALL Java_hu_notesexport_pdf_NativeRenderer_checkpointNative(
    JNIEnv *env,jclass cls,jstring input,jstring output,jstring selection,jstring dir,jint workers,jobject callback){
    (void)cls;
    if(!input||!output||!selection||!dir||!callback)return -1;
    jclass type=(*env)->GetObjectClass(env,callback);
    if(!type)return -1;
    jmethodID method=(*env)->GetMethodID(env,type,"update","(II)Z");
    if(!method)return -1;
    const char *i=0,*o=0,*s=0,*d=0;jint result=-1;
    i=(*env)->GetStringUTFChars(env,input,0);if(!i)goto done;
    o=(*env)->GetStringUTFChars(env,output,0);if(!o)goto done;
    s=(*env)->GetStringUTFChars(env,selection,0);if(!s)goto done;
    d=(*env)->GetStringUTFChars(env,dir,0);if(!d)goto done;
    struct callback_context ctx={env,callback,method};
    result=notes_render_checkpointed(i,o,s,d,workers,&ctx,report);
done:
    if(d)(*env)->ReleaseStringUTFChars(env,dir,d);
    if(s)(*env)->ReleaseStringUTFChars(env,selection,s);
    if(o)(*env)->ReleaseStringUTFChars(env,output,o);
    if(i)(*env)->ReleaseStringUTFChars(env,input,i);
    return result;
}
