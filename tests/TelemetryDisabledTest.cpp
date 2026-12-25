#include "telemetry.h"
#include <cassert>
int main() {
    assert(!telemetry::allowed());
    telemetry::caller_sends();
    telemetry::model_opened("model-private.gguf", "decoder-private.gguf", 4, 1.0);
    {
        telemetry::Speaking speaking;
        assert(!telemetry::speaking());
        telemetry::synthesized(false, "en", "private narration text", "voice-private.mtv", nullptr);
        telemetry::unsupported_language("en");
        telemetry::word_timings_read();
        telemetry::voice_created();
        telemetry::error("test", NEUTTS_OK);
    }
    assert(!telemetry::speaking());
    assert(telemetry::take_report().empty());
    assert(!telemetry::allowed());
}
