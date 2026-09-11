# Boot configuration and native gesture regression checks

## Build

Use JDK 17 and Gradle 8.13:

```powershell
./gradlew.bat :app:testDebugUnitTest :app:assembleRelease
```

The September 11 local build completed successfully with JDK 17. The generated release APK is `app/build/outputs/apk/release/EdgeGesture-v1.3.3.apk`.

## Device checks (LSPosed enhanced mode)

1. Save distinct left/right actions and non-default trigger dimensions. Reboot, unlock, and try both edges without opening the app. The saved mappings should be restored. Repeat with gestures disabled: they must remain disabled.
2. Change and save actions, lock/unlock and turn the display off/on repeatedly. Actions must not revert to defaults.
3. Finish a pointer click and immediately perform native back, home and recents gestures. Repeat rapidly, including within the 70 ms deferred-click interval. A new physical touch cancels a still-pending old click.
4. Test pointer cancel, pointer timeout, and a second finger during a claimed gesture. Subsequent native gestures must work and canceled gestures must not click.
5. On a high sampling-rate screen, start inside an edge and then move horizontally. Native back must receive the original DOWN even if the held-event buffer fills.
6. Toggle the module off/on and enable/disable other accessibility services. Check that input remains responsive.

## Remaining device-dependent behavior

OEM background restrictions and coexistence with other system input filters require real-device testing. No ADB device was connected during this change. Standard accessibility-mode auto-start is managed by Android and has not been verified or changed by this patch.
