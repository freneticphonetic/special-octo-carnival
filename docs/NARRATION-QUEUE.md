# Qualification queue

The engine remains unqualified. This is reader-independent machinery tested with a synthetic renderer, not proof of natural speech.

- A single native synthesis session produces ordered source passages on one thread. One playback consumer processes results in sequence, with a bounded queue of two completed, prefetched buffers (one further rendering may be in flight).
- The consumer advances a durable checkpoint only after an entire passage is drained, including whitespace-only spans. Stop or error leaves the unfinished passage eligible for replay. Stop is cooperative at the native-call boundary; teardown waits for the producer before destroying the model.
- A resume key hashes the source text, exact transcript, language, actual voice and model file bytes and segmentation/seed policy. Changes invalidate the previous checkpoint. The current harness stores one corpus checkpoint in private preferences; no background playback or exact in-passage resume is claimed. One AudioTrack is reused throughout a narration session.
- The bundled original English test text in app/src/main/assets/qualification/continuity-en.txt covers dialogue, paragraph transitions, abbreviations, numbers, punctuation and mixed sentence lengths. Repeated or longer public-domain books and custom authorized samples are needed for the final two-hour test.
- Device acceptance: provision approved models and a stock voice; paste/import the corpus; repeat with the custom voice and compare passage boundaries by listening. Stop mid-passage and confirm resume repeats the incomplete passage; change the model or voice and ensure old checkpoints do not resume. Test long books, network isolation, screen lock, Bluetooth, audio focus and memory/thermal behavior before production.
- Readium and Media3 integration remains gated on engine suitability, with the queue intended for reuse. A production reader must persist publication locators and exact playback offsets and use a real media session.
