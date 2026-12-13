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
