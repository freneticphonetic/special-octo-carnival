<div align="center">

# StoryShelf Carnival

**Your books. Your narrator. Your device.**

An independent Android ebook reader and on-device neural audiobook narrator by **Frenetic Research**.

![Development version](docs/badges/development.svg)
![Platform](docs/badges/platform.svg)
![Inference](docs/badges/inference.svg)
![Network](docs/badges/network.svg)

[Download APK](https://github.com/freneticphonetic/special-octo-carnival/releases) · [Build from source](#build-from-source) · [Narrators](#narrators) · [Development status](#development-status)

</div>

---

## Reading without a service

Carnival explores what a personal audiobook reader can be when neural narration runs on the reader's own hardware. Books, reading positions, voice references and generated speech belong on the device rather than behind an account or a remote inference endpoint.

The objective is not simply to make text audible. It is to make sustained listening comfortable: intelligible speech, consistent narrator identity, natural dialogue, responsive controls and continuity across passages and chapters.

## Design commitments

- **Ownership:** reading and listening should not depend on a subscription, account or remote inference service.
- **Continuity:** narrator identity, reading position and intelligibility matter more than impressive isolated demos.
- **Consent:** custom voice references are supplied by the reader with permission and remain local.
- **Evidence:** distinguish cached playback, fresh inference, automated tests and actual listening experience.

## Features

| Reading | Listening |
| --- | --- |
| Local EPUB and TXT import | On-device ZipVoice-Distill narration |
| Library, covers and contents | Global narrator and per-book overrides |
| Bookmarks and resume | Buffered continuous PCM playback |
| Reading preferences | Pitch-preserving playback controls |
| Source-aligned reading positions | Media notification, audio focus and sleep timer |

Carnival packages its model, ARM64 native runtime and reference voices. The installed app requires no model downloads, account, cloud fallback, analytics SDK or INTERNET permission.

## Narrators

All six presets and custom reference voices use the same local ZipVoice-Distill engine through sherpa-onnx.

| Voice | Reference provenance |
| --- | --- |
| Aster | Original reference speaker |
| Iris | Original reference speaker |
| Rowan | Offline Flite-generated reference |
| Sage | Offline Flite-generated reference |
| Linden | Offline Flite-generated reference |
| Wren | Supplied synthetic voice comparison excerpt |

Custom voices can be created from a 16-bit mono or stereo PCM WAV (2–30 seconds, 8–96 kHz) and an accurate transcript after a consent confirmation. Prefer a clean, short, single-speaker excerpt of roughly 3–8 seconds, with no music or other voices. Transcribe only the words actually spoken. Use recordings you have permission to use.

Open the app’s voice management controls, import the WAV, supply a name and transcript, confirm permission, then select the voice for listening. Custom voices are experimental: intelligibility, speaker identity and generation latency may vary.

See [Wren reference notes](docs/WREN-0.1.3.md) for reference preparation and host inference evidence.

## Narration architecture

```mermaid
flowchart LR
    A[Local book] --> B[Source-aligned text]
    B --> C[Serialized narration pipeline]
    D[Voice reference] --> C
    C <--> E[Bounded PCM cache]
    C --> F[Adaptive audio reserve]
    F --> G[Android audio output]
```

- Off-thread warm-up and preparation of a short opening passage reduce avoidable startup work.
- A bounded memory cache and persistent app-private PCM cache allow reuse of previously generated speech. The disk cache targets a 256 MiB limit and evicts older entries.
- Adaptive buffering responds to synthesis latency and playback tempo.
- Source-safe text preparation avoids treating isolated dialogue punctuation as speech while preserving book positions.
- A serialized inference owner separates generation from continuous audio output.

A cached opening and a cold synthesis are different workloads. Cached playback does not establish the speed of fresh neural inference.

## What's new in 0.1.5

**Development build 6** focuses on playback reuse and measurement.

- [Persistent narration cache](https://github.com/freneticphonetic/special-octo-carnival/commit/312953adbafcfe4986020186e106a3520fd59808) for completed PCM passages.
- [Uncached render timing](https://github.com/freneticphonetic/special-octo-carnival/commit/41ecd61f3b6ccffe551e8e764832885d313c3995) and removal of duplicate cache reads.
- [Session render statistics](https://github.com/freneticphonetic/special-octo-carnival/commit/478a7231a3d8fc8bd23e5eb42faaeb36ae73ea12), including mean and recent median real-time factor (RTF) and rendered chunk count.
- [Local environment diagnostics](https://github.com/freneticphonetic/special-octo-carnival/commit/7e2ff4654acd8a37198572dc43ab94e28d4ff3a5) for charging, battery temperature, thermal status, screen state, buffering and pauses.
- Additional adaptive-reserve test coverage.

### Current main: custom voice stabilization

Custom references now use four inference steps while stock voices retain eight. Complete native custom audio is retained rather than relying on partial callbacks. Custom openings and completed passages can be reused in bounded memory; persistent PCM caching remains restricted to stock voices. Conservative edge-silence conditioning preserves the transcript and original stored recording.

These are targeted experiments, not proof of stable custom speaker identity or real-time generation. Physical-device listening and fresh-render measurements remain required.

These changes make it easier to distinguish model performance, cache reuse and device conditions during extended listening. They do not yet establish uninterrupted real-time synthesis on every device.

## Install and update

Download the ARM64 APK and `SHA256SUMS` from [Releases](https://github.com/freneticphonetic/special-octo-carnival/releases). Automated prereleases are published after successful build and unit-test checks. Verify the downloaded APK against the accompanying checksum before installing. Android 8.0 or later and an ARM64 device are required.

Back up your library before updating. If Android rejects an update because of a different debug signing certificate, retain your backup before uninstalling and reinstalling. Restore your library through the app; keep original custom voice WAVs and transcripts separately.

## Build from source

Requirements: Python 3, JDK 17, Android SDK 36, Build Tools 35.0.0 and the included Gradle 8.13 wrapper.

```sh
git clone https://github.com/freneticphonetic/special-octo-carnival.git
cd special-octo-carnival
python3 scripts/stage-assets.py
sha256sum -c docs/ASSET-SHA256SUMS
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

The build-time staging script supports recovery from an incomplete asset checkout. Build-time dependency retrieval is separate from the installed app's offline operation.

The ARM64 debug APK is generated under `app/build/outputs/apk/debug/`.

Application ID: `com.alex.storyshelf.carnival`. Carnival installs separately from existing StoryShelf editions. Debug APKs are development-signed; Android may require a fresh installation if the signing certificate changes. Preserve wanted app data before uninstalling.

## Diagnostics and verification

Advanced diagnostics record startup timing, opening cache use, render RTF, underruns, refills, buffering and device conditions. Logs can be exported to Downloads on Android 10+ with write/readback verification, or shared from a retained local copy. Review diagnostic contents before sharing them.

| Documentation | Purpose |
| --- | --- |
| [0.1.3 engineering notes](docs/CARNIVAL-0.1.3.md) | Prepared openings, dialogue handling and export repairs |
| [0.1.3 verification](docs/VERIFICATION-0.1.3.md) | Historical build, package and host test evidence |
| [Dependency provenance](docs/DEPENDENCIES.md) | Model and runtime provenance |
| [Commit history](https://github.com/freneticphonetic/special-octo-carnival/commits/main/) | Subsequent implementation changes |
| [GitHub Actions](https://github.com/freneticphonetic/special-octo-carnival/actions) | Build and test workflow results |

## Development status

Carnival is an experimental development project, not a certified commercial distribution. The documented 0.1.3 verification includes 39 passing focused host tests, a JNI regression probe and an Android debug build. Those historical results are not a verification report for 0.1.5.

Current priorities include physical-device latency, sustained narrator identity, naturalness, chapter continuity, cache behavior and reliable playback under varying thermal and power conditions.

## Project philosophy

Local execution is a design commitment, not an optional service tier. The reader should retain control of their library, narration preferences and listening experience. Improvements should be observable, reproducible where possible, and described without confusing engineering intentions with measured results.

---

<div align="center">

**Frenetic Research**

Ⓐ All User Agency Reserved

</div>
