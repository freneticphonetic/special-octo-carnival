# Carnival 0.1.3: verified diagnostics, prepared openings, Wren reference

## Diagnostics

On Android 10+, Export diagnostic log writes directly to the Downloads collection
without opening DocumentsUI or requesting storage permissions. It creates a
pending text entry, writes and closes the UTF-8 bytes, reopens it and verifies
exact content, then publishes it. The success message includes the actual
Downloads filename. A failed write/readback/publication removes the pending
entry and reports failure; it cannot announce a successful empty log.

The complete report is first preserved atomically in app-private storage.
Share latest diagnostic log exposes only that directory through a read-granted,
non-exported FileProvider. It is available even after a Downloads failure.
Android 8/9 retain the document picker and use the same verified writer.

The reported 0.1.2 export glitch was not accompanied by a trace. This repair
removes the picker transition from the normal Pixel flow and verifies persistence;
it does not claim a retrospectively proven cause for the old glitch.

## What was recovered from StoryShelf 0.5.5

Source: StoryShelf-0.5.5-source.zip, SHA-256
`c59a1c2c6ae6e3d26a148ba7b19281c88cc733bf2fa4b924151e50b23815ea7d`.
Inspected its actual Playback, AudioReserve, GpuKokoro, PocketInput, controller,
voice-pipeline documentation and 0.5.5 handoff.

Carnival already had its serialized inference owner, continuous output,
sample-preserving pause, heard-frame cursor, duration reserve and bounded cache.
Kokoro's GPU runtime/model is different from ZipVoice; copying its adapter would
replace the cloning engine. This update keeps ZipVoice and applies the relevant
working behaviors:

- Restore off-thread inference warm-up before reporting the voice ready.
- Prepare exactly one short, source-aligned opening on load/open/idle seek or
  narrator-setting changes. It reuses the existing 45-second bounded PCM cache.
  No chapter pre-render, disk audio cache or second inference owner is added.
- A matching opening already in flight finishes once and is reused when Play
  arrives. Changed text, pronunciation or voice produces a different cache key;
  cancellation prevents old preparations entering the cache. Playback never
  waits for a queue of speculative full passages.
- Report whether the opening actually used prepared PCM in diagnostics. The
  benefit is a prepared start; fresh uncached synthesis still costs model time.
- Refill after starvation according to recent slow-chunk latency and playback
  tempo, bounded to 2–8 seconds, rather than repeatedly resuming on a fixed small
  reserve that can drain before the next synthesis result.
- Port 0.5.5's quote-tail repair into the ZipVoice input boundary. Dialogue
  delimiters do not become separate utterances; word-internal apostrophes and
  spoken words stay intact. Nonverbal-only spans advance source positions with
  an empty final marker instead of requesting neural speech. Source books and
  their UTF-16 offsets are unchanged. Native streaming thresholds stay 100/30;
  Pocket's 360-character batching is not appropriate for ZipVoice startup.

## Wren

Wren keeps persisted ID 1003 and now uses the supplied synthetic voice recording
instead of the earlier synthetic placeholder. See WREN-0.1.3.md for the exact
reference interval, verified transcript and host inference evidence. The other
five presets and custom voice IDs are unchanged. Four synthesis steps and the
existing model/runtime remain unchanged. Voice naturalness and target similarity
still need Alex's listening comparison; nonempty PCM alone cannot establish them.
