# vitRemote v4 handoff

This is a separate source archive based on the working v3 project.

- `V3-ORIGINAL-TO-V3-EXPLANATION.md`: detailed original-to-v3 explanation and representative Kotlin code.
- `ORIGINAL-TO-V3.patch`: complete unified source diff from the uploaded original `3-main (2).zip` to working v3.
- `V4-CHANGELOG.md`: exact v4 changes and test plan.
- `V3-TO-V4.patch`: complete v3-to-v4 source diff (the supplied artwork is also included as a binary resource).
- `AI-HANDOFF-PROMPT-V4.md`: full prompt for another AI agent.
- `app/src/main/res/drawable-nodpi/kita_accessibility_guide.png`: exact supplied guide image.

The 18:27 recording demonstrates the installed-app package picker repeatedly returning to the top. It is not a cloud-video stream recording. v4 replaces the Spinner dropdowns with searchable pickers that retain per-selector query and scroll position while the settings Activity remains open. No cloud video transport fix is claimed from that recording.

Build command (run in an Android/Gradle environment with network access):

```bash
bash gradlew :app:assembleDebug
```

Build status in the preparation environment: not compiled; Gradle 9.5.0 could not be downloaded because `services.gradle.org` was unreachable. ZIP integrity and image dimensions were checked. Physical-device tests remain required.
