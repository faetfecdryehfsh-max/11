# vitRemote performance update

## Goals

- Keep Firebase remote commands and accessibility actions at the front of the service's work.
- Reduce avoidable main-thread queue hops and gesture dispatch delay.
- Keep background features available, but make their work bounded, opt-in, and rate-limited.
- Keep the existing WebSocket, Firebase command vocabulary, accessibility tree/tap/scroll, kiosk, physical-block, website-task, and screen-sharing code paths intact.

## Source changes

### `app/src/main/java/com/vvtool/vitremote/RemoteService.kt`

- Firebase commands now execute immediately when their callback is already on Android's main/service looper; a Handler post is used only if the callback arrives from another thread.
- Remote gestures are enqueued inline when already on the main looper instead of always taking an extra `Handler.post` turn.
- Feature 8 now runs only when its remote feature flag is enabled and a specific target package is selected. It runs at most once every 5 seconds and traverses at most 180 nodes / stores at most 120 structure entries.
- Feature 8 stores view IDs, class names, and clickable metadata only. It no longer uploads screen text, editable-field contents, or password values.
- Feature 9 now requires its feature flag and an explicit target package. It stores event type and view class only; event text is not uploaded. Repeated content-change events are throttled to one per second.

### `app/src/main/java/com/vvtool/vitremote/AppPilotFirebaseBridge.kt`

- Removed a redundant `main.post` between Firebase command receipt and the command executor. The bridge still marks commands RECEIVED/RUNNING, preserves expiry and deduplication, and reports the final result as before.
- The 4-second heartbeat remains a presence heartbeat; it is not used as a command polling interval and was not changed.

### `app/src/main/java/com/vvtool/vitremote/Feature7TaskEngine.kt`

- Added a 1-second per-task repeat guard to collapse bursts of accessibility content-change events. Configured tasks and their existing triggers/delays remain available.

### `app/src/main/res/xml/accessibility_config.xml`

- Added click, scroll, and selection event types required by Feature 9's existing event mapping.
- Reduced accessibility event notification timeout from 300 ms to 75 ms to reduce batching delay for accessibility-event-driven features. This setting does not control Firebase command delivery.

### `admin/index.html`

- Updated Feature 8/9 descriptions to match the privacy-minimized behavior.
- Fixed the command status watcher so SUCCESS/FAILED/EXPIRED/CANCELLED and the device result message are shown before the listener is detached.

## Important behavior notes

- Feature 8 and Feature 9 now require both their feature switch to be ON and a specific app package selected. Blank target means no background capture for these features.
- Feature 8 is now a UI-structure snapshot, not a text scraper. This deliberately avoids collecting typed or private on-screen content.
- Feature 9 is event metadata only; it does not record text typed into fields.
- Android still controls AccessibilityService scheduling, gesture dispatch, foreground restrictions, and MediaProjection consent. No app can guarantee literal zero-millisecond execution or bypass Android permission prompts.

## Build and test

The source archive could not be compiled in this environment because the Gradle wrapper needed to download Gradle 9.5.0 and network access to `services.gradle.org` was unavailable. Build locally with:

```bash
bash gradlew :app:assembleDebug
```

Then test on the target Android device with Accessibility enabled and the app's battery setting unrestricted. Measure command receipt-to-start and start-to-result separately. Test TAP, A11Y_TAP, BACK, HOME, SWIPE, A11Y_TREE, and screen sharing while Feature 8/9 are OFF, then repeat with the selected background features ON.

## Performance v2: command-response latency follow-up

The follow-up recording showed that commands eventually execute, but their response is delayed. The live preview had been intentionally stopped during the recording and was not treated as a fault.

Additional changes in v2:

- `app/src/main/java/com/vvtool/vitremote/Feature7TaskEngine.kt`: filter enabled tasks for the current package before reading the accessibility tree; skip tree traversal entirely for APP_ACTIVE-only tasks; throttle ACCESSIBILITY_TEXT tree scans to one per package every 400 ms; exclude password nodes from text-trigger matching. This reduces synchronous work on the AccessibilityService callback thread while preserving configured task triggers.
- `app/src/main/java/com/vvtool/vitremote/RemoteService.kt`: update the physical-block overlay only when the foreground package actually changes, rather than enqueueing a WindowManager update for every accessibility event.

These changes target main-thread contention, a plausible source of the observed command delay. They do not guarantee zero latency: Firebase delivery, Android scheduling, app launch time, and OEM AccessibilityService behavior remain outside the app's control. The v2 ZIP passed archive-integrity validation; an Android Gradle build/device latency test has not been completed here.


## v3 follow-up: Feature 1 app-detection launch

- `RemoteService.kt`: Feature 1 now checks its enabled flag, handles both window-state and windows-changed transitions, rearms when the user leaves the selected package, and starts the WebView directly from the AccessibilityService callback without an extra main-handler post. The previous fixed two-second suppression was replaced with entry-based duplicate suppression.
- `AppPilotActivity.kt`: detection launches now carry the selected package and its resolved website URL. `onNewIntent()` reloads the correct configured URL when an existing WebView Activity is reused, and no longer silently ignores a detection intent without URL extras.
- The WebView launch is an explicit, visible Activity on the device; Android may still defer foreground launches under system/OEM restrictions.
