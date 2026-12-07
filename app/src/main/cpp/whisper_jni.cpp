#include <jni.h>
#include <whisper.h>
#include <algorithm>
#include <atomic>
#include <string>
#include <vector>
#include <cstdint>
#include <memory>

struct Engine { whisper_context *ctx; std::atomic<bool> stop{false}; std::atomic<int> progress{0}; };
static void fail(JNIEnv *e,const char *msg) { e->ThrowNew(e->FindClass("java/io/IOException"),msg); }
extern "C" JNIEXPORT jlong JNICALL Java_com_listeningmarker_app_OfflineWhisper_open(JNIEnv *e,jclass,jstring model) {
 const char *p=e->GetStringUTFChars(model,nullptr);
 if(!p)return 0;
 auto c=whisper_context_default_params(); c.use_gpu=false;
 auto *ctx=whisper_init_from_file_with_params(p,c);
 e->ReleaseStringUTFChars(model,p);
 if(!ctx){fail(e,"Whisper model load failed");return 0;}
 auto *engine=new Engine;engine->ctx=ctx;return reinterpret_cast<jlong>(engine);
}
extern "C" JNIEXPORT void JNICALL Java_com_listeningmarker_app_OfflineWhisper_cancel(JNIEnv *,jclass,jlong handle) {
 if(handle)reinterpret_cast<Engine*>(handle)->stop.store(true);
}
extern "C" JNIEXPORT jint JNICALL Java_com_listeningmarker_app_OfflineWhisper_nativeProgress(JNIEnv *,jclass,jlong handle) {
 return handle?reinterpret_cast<Engine*>(handle)->progress.load():0;
}
extern "C" JNIEXPORT void JNICALL Java_com_listeningmarker_app_OfflineWhisper_close(JNIEnv *,jclass,jlong handle) {
 if(!handle)return;auto *a=reinterpret_cast<Engine*>(handle);whisper_free(a->ctx);delete a;
}
extern "C" JNIEXPORT jobjectArray JNICALL Java_com_listeningmarker_app_OfflineWhisper_infer(JNIEnv *e,jclass,jlong handle,jshortArray pcm,jint threads) {
 if(!handle){fail(e,"No Whisper context");return nullptr;}
 auto *a=reinterpret_cast<Engine*>(handle);
 jsize n=e->GetArrayLength(pcm);std::vector<jshort> raw(n);e->GetShortArrayRegion(pcm,0,n,raw.data());
 if(e->ExceptionCheck())return nullptr;
 std::vector<float> samples(n);for(int i=0;i<n;i++)samples[i]=raw[i]/32768.0f;
 auto p=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
 p.n_threads=std::max(1,std::min(threads,6));p.language="en";p.translate=false;p.no_context=true;p.no_timestamps=false;p.token_timestamps=true;
 p.print_progress=false;p.print_realtime=false;p.print_timestamps=false;p.print_special=false;
 p.abort_callback=[](void *u)->bool{return static_cast<Engine*>(u)->stop.load();};p.abort_callback_user_data=a;
 if(a->stop.load()||whisper_full(a->ctx,p,samples.data(),n)!=0){fail(e,"Whisper cancelled or inference failed");return nullptr;}
 std::vector<std::string> tokens;
 for(int s=0;s<whisper_full_n_segments(a->ctx);s++){
   auto seg0=whisper_full_get_segment_t0(a->ctx,s);
   auto seg1=whisper_full_get_segment_t1(a->ctx,s);
   for(int i=0;i<whisper_full_n_tokens(a->ctx,s);i++){
     auto d=whisper_full_get_token_data(a->ctx,s,i);
     if(d.id>=whisper_token_eot(a->ctx))continue;
     const char *q=whisper_full_get_token_text(a->ctx,s,i);if(!q)continue;
     // Only English ASCII is needed for question detection. Preserve spaces and punctuation.
     std::string word;for(;*q;q++){unsigned char ch=*q;word+=(ch>=32&&ch<127)?char(ch):' ';}
     int64_t t=(d.t0>=seg0&&d.t0<=seg1&&d.t1>=d.t0)?d.t0*10:-1;
     tokens.push_back(std::to_string(t)+"\t"+std::to_string(d.p)+"\t"+word);
   }
   tokens.push_back("-1\t0\t ");
 }
 auto clazz=e->FindClass("java/lang/String");
 auto arr=e->NewObjectArray(tokens.size(),clazz,nullptr);if(!arr)return nullptr;
 for(size_t i=0;i<tokens.size();i++){auto str=e->NewStringUTF(tokens[i].c_str());e->SetObjectArrayElement(arr,i,str);e->DeleteLocalRef(str);if(e->ExceptionCheck())return nullptr;}
 return arr;
}

extern "C" JNIEXPORT jobjectArray JNICALL Java_com_listeningmarker_app_OfflineWhisper_inferCaptions(JNIEnv *e,jclass,jlong handle,jshortArray pcm,jint threads,jboolean accurate) {
 if(!handle){fail(e,"No Whisper context");return nullptr;}
 auto *a=reinterpret_cast<Engine*>(handle);
 jsize n=e->GetArrayLength(pcm);std::vector<jshort> raw(n);e->GetShortArrayRegion(pcm,0,n,raw.data());
 if(e->ExceptionCheck())return nullptr;
 std::vector<float> samples(n);for(int i=0;i<n;i++)samples[i]=raw[i]/32768.0f;
 auto p=whisper_full_default_params(accurate?WHISPER_SAMPLING_BEAM_SEARCH:WHISPER_SAMPLING_GREEDY);
 if(accurate){p.beam_search.beam_size=2;}
 a->progress.store(0);p.temperature=0.0f;p.temperature_inc=0.0f;p.greedy.best_of=1;
 p.progress_callback=[](whisper_context *,whisper_state *,int value,void *u){static_cast<Engine*>(u)->progress.store(value);};p.progress_callback_user_data=a;
 p.n_threads=std::max(1,std::min(threads,4));p.language="en";p.translate=false;p.no_context=true;p.no_timestamps=false;p.token_timestamps=true;
 p.print_progress=false;p.print_realtime=false;p.print_timestamps=false;p.print_special=false;
 p.abort_callback=[](void *u)->bool{return static_cast<Engine*>(u)->stop.load();};p.abort_callback_user_data=a;
 if(a->stop.load()||whisper_full(a->ctx,p,samples.data(),n)!=0){fail(e,"Whisper cancelled or inference failed");return nullptr;}
 a->progress.store(100);
 std::vector<std::string> tokens;
 for(int s=0;s<whisper_full_n_segments(a->ctx);s++){
   int64_t seg0=whisper_full_get_segment_t0(a->ctx,s)*10,seg1=whisper_full_get_segment_t1(a->ctx,s)*10;
   if(seg1<=seg0)continue;
   int64_t last=seg0;
   for(int i=0;i<whisper_full_n_tokens(a->ctx,s);i++){
     auto d=whisper_full_get_token_data(a->ctx,s,i);
     if(d.id>=whisper_token_eot(a->ctx))continue;
     const char *q=whisper_full_get_token_text(a->ctx,s,i);if(!q)continue;
     std::string word;for(;*q;q++){unsigned char ch=*q;word+=(ch>=32&&ch<127)?char(ch):' ';}
     int64_t t0=d.t0*10,t1=d.t1*10;
     if(t0<seg0||t0>=seg1||t1<=t0||t1>seg1){t0=std::min(last,seg1-1);t1=seg1;}
     else last=t1;
     tokens.push_back(std::to_string(t0)+"\t"+std::to_string(t1)+"\t"+word);
   }
   tokens.push_back("END");
 }
 auto cls=e->FindClass("java/lang/String");
 auto arr=e->NewObjectArray(tokens.size(),cls,nullptr);if(!arr)return nullptr;
 for(size_t i=0;i<tokens.size();i++){auto str=e->NewStringUTF(tokens[i].c_str());e->SetObjectArrayElement(arr,i,str);e->DeleteLocalRef(str);if(e->ExceptionCheck())return nullptr;}
 return arr;
}
