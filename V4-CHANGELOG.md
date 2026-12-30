# vitRemote v4 update — package search, active-app monitor and opt-in launcher icon

## Included in this source update

- Added one package-search field to the admin console. It filters the independent app selectors by app label or package ID, while preserving each selector's current value and scroll position.
- Added a Feature 11 active-app status panel. It displays the foreground package and label already reported by the Android accessibility service, plus the last report time. It does not turn Feature 11 into a full installed-app inventory or Telegram integration.
- Changed launcher-icon auto-hide to be opt-in by default. The device user can enable it from the on-device guide. Existing manual hide/show commands and the restore-notification path remain in place. Android Settings and the Accessibility service remain available for app identification and removal.
- Kept the existing full-screen accessibility guide, editable accessibility disclosure setting, cloud-video-only fullscreen, and Feature 6 node auto-refresh.

## Preserved

The existing remote command bridge, gesture dispatch, Feature 1 app detection/WebView flow, WebRTC signaling and capture implementation, package picker in Android settings, and existing feature configuration remain unchanged by this update.

## Validation

- Admin JavaScript syntax check: passed with Node.js `node --check`.
- ZIP integrity: checked after rebuilding the archive.
- Android Gradle build: not completed. The Gradle wrapper attempted to download Gradle 9.5.0, but this environment could not resolve `services.gradle.org` (`UnknownHostException`). This is an environment/network limitation, not a successful build result.
- Physical-device testing: not performed. Please verify on the target Android device before deployment.
