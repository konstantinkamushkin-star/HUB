# Manual checklist: background video processing (device)

1. Start video enhance in Dive Editor → minimize for 2+ minutes → local push “ready” → open app → result in processing gallery, audio present.
2. Cancel during upload → no success push, UI shows retry/cancel cleanly.
3. Airplane mode → offline Bech (or clear fail); keep app open for offline path.
4. Kill app after upload starts → relaunch → job completes via background session reconnect (or resumeIncompleteJobs).
5. Confirm on-screen hint: can minimize / notify when ready (`videoProcessingBackgroundHint`).
