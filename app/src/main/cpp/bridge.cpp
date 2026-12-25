#include <jni.h>
#include <neutts.h>
#include <memory>
#include <string>
#include <vector>
#include <stdexcept>
struct Session { neutts_model* model = nullptr; neutts_voice* voice = nullptr; ~Session(){ if(voice) neutts_voice_close(voice); if(model) neutts_model_close(model); } };
// JNI modified UTF-8 is not standard UTF-8; convert through Java's UTF-8 encoder.
static std::string utf8(JNIEnv* e, jstring s) {
    jclass c=e->FindClass("java/lang/String"); jmethodID m=e->GetMethodID(c,"getBytes","(Ljava/lang/String;)[B");
    jstring charset=e->NewStringUTF("UTF-8"); auto a=(jbyteArray)e->CallObjectMethod(s,m,charset); e->DeleteLocalRef(charset); e->DeleteLocalRef(c);
    if(!a || e->ExceptionCheck()) throw std::runtime_error("UTF-8 conversion failed");
    std::string r(e->GetArrayLength(a),'\0'); e->GetByteArrayRegion(a,0,r.size(),reinterpret_cast<jbyte*>(r.data())); e->DeleteLocalRef(a); return r;
}
static void fail(JNIEnv* e,const char* msg) { if(!e->ExceptionCheck()) e->ThrowNew(e->FindClass("java/lang/IllegalStateException"),msg); }
static void check(neutts_status s) { if(s!=NEUTTS_OK) throw std::runtime_error(neutts_last_error()); }
#define JNI_NAME(n) Java_org_freneticresearch_carnival_NativeEngine_##n
extern "C" JNIEXPORT jlong JNICALL JNI_NAME(open)(JNIEnv* e,jclass,jstring b,jstring d,jstring data) {
    try { if(neutts_telemetry_enabled() || std::string(neutts_telemetry_url())!="") throw std::runtime_error("Network-reporting runtime rejected");
        auto p=std::make_unique<Session>(); auto a=utf8(e,b), z=utf8(e,d), dir=utf8(e,data); auto o=neutts_options_default(); o.data_dir=dir.c_str(); o.telemetry=0; o.neural_engine=NEUTTS_NEURAL_ENGINE_OFF;
        check(neutts_model_open(a.c_str(),z.c_str(),&o,&p->model)); return reinterpret_cast<jlong>(p.release());
    } catch(const std::exception& x){fail(e,x.what()); return 0;}
}
extern "C" JNIEXPORT void JNICALL JNI_NAME(select)(JNIEnv* e,jclass,jlong h,jstring path,jstring transcript,jstring lang) {
    try { auto p=reinterpret_cast<Session*>(h); auto a=utf8(e,path),b=utf8(e,transcript),c=utf8(e,lang); neutts_voice* v=nullptr; check(neutts_voice_open(p->model,a.c_str(),b.c_str(),c.c_str(),&v)); if(p->voice) neutts_voice_close(p->voice); p->voice=v; } catch(const std::exception& x){fail(e,x.what());}
}
extern "C" JNIEXPORT jfloatArray JNICALL JNI_NAME(synthesize)(JNIEnv* e,jclass,jlong h,jstring text,jstring lang,jlong seed) {
    try { auto p=reinterpret_cast<Session*>(h); if(!p->voice) throw std::runtime_error("Select a voice first"); auto t=utf8(e,text), l=utf8(e,lang); neutts_audio* raw=nullptr;
        check(neutts_synthesize(p->model,p->voice,t.c_str(),l.c_str(),static_cast<uint64_t>(seed),&raw)); std::unique_ptr<neutts_audio,decltype(&neutts_audio_free)> audio(raw,neutts_audio_free);
        if(neutts_audio_cut_short(raw)) throw std::runtime_error("Passage exceeded engine duration; no incomplete audio played"); size_t n=0; auto samples=neutts_audio_samples(raw,&n); if(!samples || n==0 || n>720000) throw std::runtime_error("Invalid audio length"); auto result=e->NewFloatArray(n); if(result) e->SetFloatArrayRegion(result,0,n,samples); return result;
    } catch(const std::exception& x){fail(e,x.what()); return nullptr;}
}
extern "C" JNIEXPORT jint JNICALL JNI_NAME(encode)(JNIEnv* e,jclass,jlong h,jstring encoder,jfloatArray pcm,jint rate,jstring transcript,jstring lang,jstring out) {
    try { auto p=reinterpret_cast<Session*>(h); auto a=utf8(e,encoder),b=utf8(e,transcript),c=utf8(e,lang),d=utf8(e,out); std::vector<float> samples(e->GetArrayLength(pcm)); e->GetFloatArrayRegion(pcm,0,samples.size(),samples.data()); uint32_t warnings=0;
        check(neutts_voice_create_ex(p->model,a.c_str(),samples.data(),samples.size(),rate,b.c_str(),c.c_str(),d.c_str(),&warnings)); return warnings;
    } catch(const std::exception& x){fail(e,x.what()); return -1;}
}
extern "C" JNIEXPORT void JNICALL JNI_NAME(destroy)(JNIEnv*,jclass,jlong h){delete reinterpret_cast<Session*>(h);}
