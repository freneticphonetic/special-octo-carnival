// Frenetic Research replacement for NeuTTS runtime/src/telemetry.cpp.
// Deliberately removes all usage collection while retaining the internal ABI.
// Upstream telemetry.h is supplied by the separately acquired NeuTTS checkout.
#include "telemetry.h"
namespace telemetry {
bool allowed(){return false;}
void caller_sends(){}
void model_opened(const char*,const char*,int,double){}
void synthesized(bool,const std::string&,const char*,const std::string&,const mtts_result*){}
void unsupported_language(const std::string&){}
void word_timings_read(){}
void voice_created(){}
void error(const char*,neutts_status){}
Speaking::Speaking()=default;
Speaking::~Speaking()=default;
bool speaking(){return false;}
std::string take_report(){return {};}
}
