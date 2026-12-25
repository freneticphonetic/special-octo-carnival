# Roadmap
1. Foundation: charter, architecture, dependency policy and acceptance gates.
2. Intake: review NeuTTS license and gated artifacts; pin and audit native source and toolchain. Acquire only authorized artifacts.
3. Qualification prototype: build native runtime from audited source; minimal ARM64 Android app with preset and custom voice creation, local playback and diagnostics. Run continuity, throughput and offline tests. Stop integration if candidate fails.
4. Reader integration: adapt Readium example; local library, EPUB rendering, locators, continuous narration and resume. Reuse Media3 and existing StoryShelf code where compatible.
5. Audiobooks: local imports, chapter navigation, sleep timer, bookmarks, background controls and speed.
6. Narration refinement: pronunciation dictionaries, natural segmentation, word alignment, bounded buffering and cache.
7. Custom voice UI: import sample and transcript, preview, global selection, deletion and export. Production consent before encoding.
8. Release: dependency notices, reproducible local build procedure, accessibility, offline and extended playback qualification.

No dates or release claims until evidence exists. Existing StoryShelf remains independent.
