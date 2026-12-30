# Original `3-main (2).zip` → working v3: detailed source explanation

This document describes the source differences between the uploaded original project and `vitRemote-performance-v3.zip`. The complete machine-readable unified patch is `ORIGINAL-TO-V3.patch` in this archive. The v3 project also contains `PERFORMANCE-CHANGES.md`.

## Main result

The v3 changes reduce avoidable work on the Android AccessibilityService main thread, make Feature 1 selected-app detection re-arm on leaving/re-entering the target, and reduce optional background accessibility scans and telemetry. They do not change Firebase's network delivery guarantees or make Android actions literally zero-latency.

## File-by-file changes

### `app/src/main/java/com/vvtool/vitremote/RemoteService.kt`

1. Adds `lastFeature9ContentAt` for content-event throttling.
2. Firebase command callback executes directly if already on the main looper; only callbacks arriving off-main are posted. This removes one redundant main-queue turn.
3. Replaces the old `lastDetectedPackage` + `lastDetectedAt` two-second debounce with `lastAutoOpenedPackage`. Leaving the selected package clears the guard; entering it again can launch Feature 1 without waiting for a fixed two-second timeout.
4. Handles `TYPE_WINDOW_STATE_CHANGED` and `TYPE_WINDOWS_CHANGED` for app transitions.
5. Requires Feature 1 to be enabled and a target package to match.
6. Passes both target package and configured URL to `AppPilotActivity` and uses `CLEAR_TOP | SINGLE_TOP`, allowing reused Activities to receive the new intent.
7. Updates physical-shield UI only when the active package actually changes, rather than on every accessibility event.
8. Feature 8 is opt-in and requires an explicitly selected package. It captures bounded structural metadata, not text labels or editable/password values; scan bounds are reduced and interval increased to 5 seconds.
9. Feature 9 is opt-in and package-scoped, emits event type/class metadata only, and throttles repetitive content-change events to one per second.
10. Remote gesture enqueue runs immediately when already on the main looper; it posts only when called from another thread.

### `app/src/main/java/com/vvtool/vitremote/AppPilotFirebaseBridge.kt`

Removes an extra `main.post` around `executeCommand`. Firebase's Android listeners are normally delivered on the main looper; the command can start in the callback turn. The exception-to-failed-result behavior remains.

### `app/src/main/java/com/vvtool/vitremote/Feature7TaskEngine.kt`

1. Adds per-package text-scan timestamps and a 400 ms minimum text-scan interval.
2. Filters enabled tasks for the current package before reading the accessibility tree.
3. Runs `APP_ACTIVE` tasks on window transitions without traversing the tree.
4. Traverses the tree only when an enabled `ACCESSIBILITY_TEXT` task needs it.
5. Excludes password nodes from collected text.
6. Adds a one-second per-task repeat guard to collapse event bursts.

### `app/src/main/res/xml/accessibility_config.xml`

Adds click, scroll and selection event types and lowers `notificationTimeout` from 300 ms to 75 ms. This affects accessibility event notification batching; it does not control Firebase listener latency.

### `admin/index.html`

Fixes the command status/result display so the browser does not detach its command-state listener before the terminal result can be shown. This is feedback clarity, not a guarantee that Android executed the action sooner.

## How the combined change improves responsiveness

Android accessibility callbacks and UI actions share the service's main thread. The original code did repeated tree traversal and repeated shield view updates in response to high-volume content/focus events. It also added avoidable `Handler.post` turns to command execution and gesture queue insertion. v3 reduces that contention and removes those extra queue turns. Feature 1's old fixed two-second suppression could also delay a legitimate re-entry; v3 instead tracks whether the selected app was left and entered again.

The result is lower avoidable local scheduling overhead. Firebase delivery, device scheduling, OS animation, app launch time and Accessibility gesture completion can still add latency.

## Important safety/privacy changes

The original Feature 8/9 path could capture screen labels and event text. v3 changes these to opt-in, package-scoped metadata and avoids typed text/password collection. Do not restore raw text collection as a performance workaround.

## Key v3 code patterns

### Main-thread-aware dispatch in `RemoteService.kt`

```kotlin
if (Looper.myLooper() == Looper.getMainLooper()) {
    executeAppPilotCommand("$command:$argument", complete)
} else {
    main.post { executeAppPilotCommand("$command:$argument", complete) }
}
```

### Direct command execution in `AppPilotFirebaseBridge.kt`

```kotlin
try {
    executeCommand(command, argument) { ok, message ->
        finishCommand(commandId, ok, message)
    }
} catch (e: Exception) {
    finishCommand(commandId, false,
        "Executor crashed: ${e.message ?: e.javaClass.simpleName}")
}
```

### Feature 1 selected-app entry handling in `RemoteService.kt`

```kotlin
val isWindowTransition = e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
    e.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
if (!isWindowTransition || eventPkg.isBlank()) return

val target = AppPilotPrefs.detectionTarget(this)
if (eventPkg != packageName && eventPkg != target) {
    lastAutoOpenedPackage = ""
    return
}
if (eventPkg == packageName || target.isBlank() ||
    !AppPilotPrefs.featureEnabled(this, 1, true) ||
    eventPkg != target || lastAutoOpenedPackage == target) return

val configuredUrl = AppPilotWebsiteConfig.websiteFor(this, target)
startActivity(Intent(this, AppPilotActivity::class.java).apply {
    putExtra(AppPilotActivity.EXTRA_DETECTION_PACKAGE, target)
    putExtra(AppPilotActivity.EXTRA_DETECTION_URL, configuredUrl)
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
})
lastAutoOpenedPackage = target
```

### Feature 7 pre-filter and throttling

```kotlin
val matchingTasks = tasks.filter { it.enabled && it.packageName == pkg }
if (matchingTasks.isEmpty()) return

val appActiveTasks = matchingTasks.filter { it.trigger == "APP_ACTIVE" }
if (windowChange) {
    appActiveTasks.forEach { schedule(context.applicationContext, it) }
    return
}

val textTasks = matchingTasks.filter {
    it.trigger == "ACCESSIBILITY_TEXT" && it.matchText.isNotBlank()
}
if (textTasks.isEmpty()) return
val now = SystemClock.elapsedRealtime()
if (now - (lastTextScanAt[pkg] ?: 0L) < 400L) return
lastTextScanAt[pkg] = now
```

The full exact differences, including all surrounding code, are in `ORIGINAL-TO-V3.patch`.
