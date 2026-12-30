# Full handoff prompt for another AI agent

You are continuing the user's Android/Kotlin + Firebase + WebRTC project `vitRemote`. Use this archive as the starting point. It is based on the user's original `3-main (2).zip` plus the working v3 performance changes, and v4 adds a searchable package picker and the exact supplied Kita activation-guide artwork.

## User-reported working baseline

The user reports that v3 now meets expectations for remote tapping and other controls. Treat these as regression-critical:
- `REMOTE_TAP`
- `HOME`
- `RECENTS`
- `BACK`
- swipe/scroll and accessibility node actions
- Feature 1 selected-app detection and WebView opening

Do not rewrite these paths unless instrumented evidence proves a defect. Preserve v3's main-thread-aware dispatch and Feature 7/8/9 changes.

## v4 package-selection issue and implemented fix

The user's 2026-12-21 18:27:39 recording shows the AppPilot installed-app selection screen. The long native Spinner dropdown repeatedly dismisses and appears again at the top while the user is choosing apps. This is not a cloud video stream recording. The v4 replacement in `AppPilotSettingsActivity.kt` uses searchable app-picker dialogs and remembers query and scroll position independently per selector during the Activity session. Validate that selecting a package changes only its selector and that all feature targets save correctly.

## v4 accessibility guide

`AccessibilityGuideActivity.kt` now uses the exact supplied image at `app/src/main/res/drawable-nodpi/kita_accessibility_guide.png`. Transparent accessible hit targets align with the two illustrated buttons. The first opens Android battery exemption settings. The second presents the existing Accessibility disclosure and then opens Android Accessibility settings. Status labels reflect actual OS permission state. Do not replace the image with a newly generated approximation or remove Android's explicit consent screens.

## Remaining work: cloud video, if the user supplies a recording of an active stream

The package-selection recording does not establish a WebRTC failure. Do not claim it does. The video architecture is:
- `ProjectionActivity.kt`: MediaProjection consent and service start.
- `CloudWebRtcCaptureService.kt`: Android MediaProjection capture and WebRTC sender.
- Firebase Realtime Database: offer/answer/ICE signaling.
- `admin/index.html`: browser RTCPeerConnection, video element, decoded-frame watchdog and remote input.
- Optional TURN configuration is read from Firebase. STUN alone may fail behind restrictive NAT/mobile networks.
- `CaptureService.kt` and `WebServer.kt` implement a separate local video path.

If the user reports a cloud stream problem, request a recording showing the preview actively running and collect sender frame counters, ICE state, track mute/readyState, decoded-frame timestamps, video dimensions, and browser errors. Distinguish:
1. Sender produces zero frames: investigate MediaProjection/capturer/encoder.
2. Sender frames positive, ICE failed/disconnected: investigate ICE candidate exchange and TURN reachability.
3. ICE connected but no decoded frames: investigate SDP, codec, track state and browser decode.
4. Decoded frame counter advances but picture looks static: investigate rendering/compositing.

Do not hardcode TURN credentials. Use secure short-lived credentials via the existing Firebase config mechanism. Do not bypass MediaProjection consent.

## Engineering constraints

- Keep accessibility node operations on the AccessibilityService main/service thread.
- Do not put WebRTC renegotiation, capture restarts, image processing or telemetry work on that thread.
- Keep Feature 8/9 opt-in, package-scoped and privacy-minimal. Never collect passwords, PINs, private messages or raw screen text for diagnostics.
- Preserve Android's user-visible Accessibility and MediaProjection permission flows.
- Instrument separate timestamps: browser send, Firebase receipt, command start, Android action dispatch, gesture completion and browser result receipt.
- `QUEUED` means waiting; `RUNNING` means handler started, not necessarily that the physical action has completed.
- Do not promise zero latency. Measure actual delay.

## Deliverables

Return a separate ZIP, exact changed-file list, full patch, explanation, build result, and test matrix. State clearly what was compiled and what was physically tested. Test package selection (search, scroll, select, reopen, save/relaunch), exact guide hit targets, remote controls, Feature 1, and active cloud video on Wi-Fi and mobile data for at least 60 seconds including network switch/reconnect.
