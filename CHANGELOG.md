# Changelog

## 1.7.5 - 2026-12-31

- Upgraded **Automation Recording** with an overlaid **React Bits Crosshair** (`CrosshairAimOverlay`) and full **Back (`返回`)** recording & LSPosed-native playback:
  - Unified live gesture recording with a toggleable full-screen crosshair HUD (`color = #ffffff`, `thickness = 1dp`, `opacity = 0.85`, `smoothing = 0.35`, `clickPulse`, coordinate tags, and Accessibility target-lock brackets) overlaid directly on live touch recording rather than an isolated click-only mode.
  - Drag the `32dp` center reticle to aim without clicking underlying apps, press **Volume Up** or HUD **Sim Tap** to dispatch a real simulated tap + pulse, toggle crosshair live, undo/save (**Volume Down**)/cancel from the 2-row HUD, and record live taps, long-presses, and swipes seamlessly while the crosshair tracks touch movement.
  - Added 3-path **Back** recording (HUD **System Back**, system `KEYCODE_BACK`, and bezel inward-edge back swipes with `450ms` dedup & self-injection guard) and native `KEYCODE_BACK` / `HOME` / `RECENTS` playback in LSPosed-only mode (no Accessibility required), plus Accessibility key-event filtering (`FLAG_REQUEST_FILTER_KEY_EVENTS`) for volume-key recording without root.
- Added **Blank Automation Tasks without Target App** ("Current screen / Any app"): create, save, record, and run automation tasks directly on whatever screen is open without locking them to a single package.
- Added **Small Window / Freeform Toggle** (`freeform` / 切换小窗) across edge gestures, Pie Radial Menu (Material 3 Rounded vector icon), and Sub-Gestures, and improved **HyperOS 4 (Android 17)** Split Screen & Freeform support in LSPosed (`MiuiSoScManagerStub.exitSoSc(0)` + `TaskOrganizerController.updateSplitSnapTarget` with clean toggle exit when already in split screen).
- Redesigned full-app layout spacing and **large-font adaptive responsiveness (`fontScale >= 1.25f`)** across shared components and all 12 screens/sheets/dialogs, eliminating cramped layouts and ellipsis truncation under large display/font scales.

## 1.7.4 - 2026-12-29

- Added **Scroll to Top / Scroll to Bottom** (`scroll_to_top` / `scroll_to_bottom`) across both LSPosed and No-Root Accessibility engines, bindable to all edge gestures (swipe, double-tap, long-press), **Pie Radial Menu** slots (with official Material 3 Rounded vector icons), and **4-way Sub-Gestures** (#3):
  - **LSPosed**: Dispatches focused-window rotary-encoder `ACTION_SCROLL` bursts (`SOURCE_ROTARY_ENCODER`, zero mouse cursor / zero overscroll stretch) followed by a single clean high-velocity fling (`TOP` capped at `96dp` to stay safely below `SwipeRefreshLayout` pull-to-refresh thresholds) to avoid repeated elastic edge-bounce twitching when already at a boundary.
  - **No-Root Accessibility**: Traverses the active app window's scrollable containers (`ACTION_SCROLL_BACKWARD`/`FORWARD`), stopping immediately on `AlreadyAtBoundary`, with a single-fling gesture fallback for non-standard containers (WebView / custom canvases).
  - Automatically cancels in-flight scrolling on any new physical touch or screen-off.
- Upgraded pointer click feedback and edge double-tap feedback to pure radial short-ray **Click Spark** bursts (no outer circle ring or center dot), matching the user's configured pointer RGB color across both engines (with an inward 7-ray fan for edge double-tap).
- Upgraded edge long-press and dual-engine pointer dwell charging rings to **`StatusMark`** (rotating 8-dash track, subtle inner disc, clockwise progress arc, and animated rounded checkmark on completion), and offset the edge long-press indicator `56dp` above the trigger point (auto-flipping below near the top bezel) so the thumb no longer blocks it.

## 1.7.3 - 2026-12-29

- Fixed the **Run with `su` (Root)** toggle in the New/Edit Shell Command dialog failing to flip when tapped (#3): converted the row to a single `toggleable` switch owner (`SquishSwitch(onCheckedChange = null)`) and consumed pointer-up events in `SquishSwitch` to prevent double-toggling.
- Synced live **Shell command custom names** (`id → name` only via `shell_command_names_json`, never exposing command scripts or root flags) to `RuntimeGestureConfig` across both LSPosed and No-Root Accessibility engines so **Pie Radial Menu** title capsules and **Sub-Gesture** directional pills display the user's custom command name instead of a generic `"Shell"` label (#3).
- Added **per-edge and per-zone Sub-Gesture customization** (`Default` / `Left` / `Right` × `Full` / `Top` / `Mid` / `Bottom`, plus Bottom 3-Zone when enabled) with automatic `zone → edge → default` fallback, one-tap Reset to inherited turns, and full JSON export/import compatibility across both engines (#3).

## 1.7.2 - 2026-12-29

- Added **Custom Shell Command Library** (`shell:<id>`, up to 64 commands) with per-command **`sh` / `su` (Root) toggle**, **20 curated built-in templates** (Wi-Fi, Mobile Data, Bluetooth, Airplane Mode, NFC, Dark Mode, Auto-Rotate, DND, Battery Saver, Stay Awake, Media controls, Power Menu, Restart SystemUI, Soft Reboot, etc.), and in-app **Test Run** with live exit-code/output banner (#3):
  - Directly bindable across all **edge gestures** (including Double-Tap), **Pie Radial Menu** slots (new `Shell` tab), and **4-way Sub-Gestures** across both LSPosed and No-Root Accessibility engines.
  - Safely runs inside the EdgeGesture app process on a dedicated daemon thread (`15s` timeout) via UID-guarded `SavedConfigProvider` IPC (never blocks `system_server` input threads) and strips `useRoot` automatically when importing external JSON backups.
- Added **`-1 / +1` fine-adjustment stepper buttons** flanking every settings slider (`SettingSlider`, tap for exact ±1, press-and-hold auto-repeat with haptics) while preserving long-press reset to default (#3).
- Added **direct `#RRGGBB` Hex color input** (`HexColorInputRow`) bidirectionally synced with R/G/B sliders in both **Pie Advanced RGB** and **Pointer Custom RGB** pickers (#3).
- Fixed **LSPosed double-tap first-tap pass-through** leaking clicks to underlying apps (e.g. opening a chat in Telegram when double-tapping an edge for Pie) (#3):
  - When double-tap is enabled on an edge zone, the first tap's `DOWN/UP` stream is held and deferred for `doubleTapTimeoutMs + 28ms` (holding up to `TAP_MAX_HOLD_MS` so slow first taps never leak early at `MAX_HOLD_MS`); a matching second tap discards both taps with zero pass-through, while timeouts or taps elsewhere immediately flush the first tap to the underlying app.

## 1.7.1 - 2026-12-28

- Added **Double-Tap → Pie Radial Menu** support across both LSPosed and No-Root Accessibility engines with persistent tap-to-select / press-and-slide interaction and a 10-second idle auto-dismiss guard (#3).
- Upgraded **Sub-Gestures (2-Stage Turns)** sizing and anti-misoperation controls (#3):
  - Added **Sub-gesture HUD size (`75%–145%`)** scaling pills, text, center hub, and 4-way directional spread, and expanded max turn distance to `120dp`.
  - Added 45° diagonal dead-zone (`1.22x`), sticky direction-switch hysteresis (`1.45x`), same-axis initial-swipe momentum guard (`1.28x`), and `110ms` hold-to-escalate protection before jumping into `Pie Menu` or `One-hand Tap`.
- Refined **Pie Radial Menu** Liquid Glass material and physics:
  - Tuned frosted thick-glass orb & floating capsule rendering (higher frosted veil, curved edge refraction wall, specular lens sheen, bottom caustic reflection, delicate `0.60dp` bevel, zero drop shadows, zero outer stepped halo).
  - Replaced icon rotation / outer-ring highlight with a **2nd-order underdamped spring bounce** on the circular glass base (`stiffness = 460`, `damping = 15`, `impulse = 4.6`, subtle jelly stretch) while keeping official Material 3 Rounded icons upright with smooth color transition.
  - Updated defaults (`30%` opacity, `64dp` base diameter, `190dp` spread radius), expanded customizable ranges (`36–76dp` base size, `110–230dp` spread radius), and placed opacity, base size, and spread radius sliders together on the main Pie settings card.

## 1.7.0 - 2026-12-28

- Added **Pie Radial Menu** (`pie_menu`) across both LSPosed and No-Root Accessibility engines (#3):
  - Supports **3–8 customizable slots** binding installed **Apps** (with squircle app icons & searchable app picker), **System Actions** (rendered with official Google Material 3 Rounded vector paths), and **Automation Tasks**.
  - Styled with a zero-shadow **Liquid Glass** (`GlassSurface` + `GlassLens`) circular pin aesthetic, staggered spring bloom (`24ms`), smooth selected ↔ unselected morph, and matching floating liquid-glass title capsule.
  - Matches EdgeGesture's Material 3 Sage Light/Dark palette by default, with full customization for **base size (`36–64dp`)**, **outer/inner radius**, **glass opacity**, and **custom M3 color presets / RGB**, plus a 1:1 interactive preview stage in Settings.
- Added **Sub-Gestures (2-Stage Turns)** (`sub_gesture`) across both engines (#3):
  - Supports 4 directional second-stage turns (**Up / Down / Inward / Outward**) with configurable turn distance (`28–96dp`), hysteresis release, liquid-glass directional HUD, and chaining directly into `Pie Menu`, `One-hand Tap`, apps, system actions, or automation tasks.
- Fixed Settings navigation to maintain a proper `backStack` so pressing Back returns to the actual previous screen instead of jumping straight to Home.
- Hardened LSPosed early-init stability by making overlay `Handler` and cache initialization lazy/null-safe and adding R8 `-keep` rules for all Pie/Sub-Gesture classes.

## 1.6.1 - 2026-12-26

- Improved No-Root Accessibility double-tap and long-press reliability: switched pass-through taps to in-place `FLAG_NOT_TOUCHABLE` toggling (`updateViewLayout`) instead of tearing down/recreating edge overlays, cancelled stale pending pass-through taps on `ACTION_DOWN` and active touch sessions, added pass-through race grace (`+28ms`) and radial tap/long-press slop (`20dp` / `22dp` / `80dp` double-tap, `300ms` tap hold, `20dp` back-fallback slop), allowed long-press after a potential first tap, and raised max double-tap wait from `320ms` to `450ms` across both engines and UI (#2).
- Unified Simplified Chinese swipe wording (`划` -> `滑`) across UI strings, tutorial, and docs, and clarified Android 10+ full-screen gesture-bar limitations for Accessibility bottom/inward swipes (#2).

## 1.6.0 - 2026-12-26

- Added opt-in **Bottom Edge 3-Zone Gestures** (`Bottom Left` / `Bottom Center` / `Bottom Right`, off by default, defaulting only `Bottom Left Swipe Up` to `One-hand Tap` and leaving `Bottom Center` unmapped to protect the system gesture bar) across LSPosed, Accessibility (per-mapped-zone overlays only), Pointer, Feedback Overlay, Diagnostics, and JSON export/import (#1).
- Added opt-in **Hide from Recents** (`excludeFromRecents`) toggle under Overview → System & Controls (`MainActivity` and `AutomationActivity`) (#1).
- Added independent **Left / Right Edge** switches for Swipe Gestures and Double-Tap across config, IPC, UI, diagnostics, and logs (#2).
- Fixed Android 13 / MIUI 14 Accessibility native Back fallback (`GLOBAL_ACTION_BACK` on `ACTION_UP` when `swipe_in` is `none`) and applied Android 10–16 post-layout 200dp-capped `systemGestureExclusionRects` with clear UI guidance (#2).
- Added live native bottom-swipe animation bridge (`BottomSwipeRecentsBridge`) for `Home` and `Recents` in LSPosed mode, with automatic fallback on 3-button nav, landscape, or Accessibility.
- Tuned pointer dwell charging ring to prevent premature triggering (pre-reveal settle slop, proportional silent grace without 280ms cap, default dwell `520ms -> 750ms`, max `1500ms`, one-time v4 schema migration), polished edge long-press charging animation, and aligned pointer auto-cancel timeout with active dwell.
- Upgraded trigger previews to a 3-phone `EdgeRangePreview` (`Side` | `Top` | `Bottom`) with pure borderless feathered-mist 3-lobe rendering (removed all divider lines), added direct zone and bottom-edge toggles on `TriggerPage`, and overlaid focus-highlighted live mist preview on `ActionPage`.

## 1.5.0 - 2026-12-26

- Added 5 edge gestures (`Swipe Up`, `Swipe Down`, `Swipe In`, `Double-Tap`, `Long-Press`), 12 bindable actions (including Recents on swipe-up/down, Screenshot, Lock Screen, Split Screen, Last App, and Automation tasks), independent Left/Right vertical ranges, optional Top/Mid/Bottom 3-zone actions, and long-press zone preset sync with undo (#1).
- Added independent toggles for Swipe Gestures and Double-Tap with a one-time v3 schema upgrade migration that restores pre-existing non-`none` actions from v1.4.2 or earlier dev builds while keeping fresh installs clean.
- Added pointer hover dwell long-press and live drag-and-drop across both engines (LSPosed live `ACTION_DOWN`/`MOVE`/`UP` injection and Accessibility 2-stage `continueStroke`), plus velocity-aware pointer smoothing, gain-scaled dwell jitter tolerance, anchored dwell ring rendering, active-dwell timeout extension, thread-safety locking, and virtual `deviceId <= 0` guard hardening.
- Fixed `GlideSelect` ANR freeze when selecting `无动作` or switching actions (#2) by exiting the pointer loop immediately on selection and adding scrollable menus for long action lists; added full-`none` path regression tests.
- Redesigned Scene Guard into Material 3 Expressive Bento tiles and polished `AppBlacklistSheet`; added opt-in **Pause on Keyboard** (default **OFF** so users can keep using edge gestures while typing, #1) and the system Quick Settings tile.
- Replaced ad-hoc logging with **Timber 5.0.1** dual-process rolling logs (`RollingLogStore`, `XposedHookTree` mirroring to `XposedBridge.log`, `logcat`, and debounced IPC) and a new in-app `DiagnosticsSheet` with live health warnings, verbose trace toggle, filtering, copy, and `.txt` export.
- Added `ScreenshotHelper` priority screenshots for LSPosed on HyperOS/newer Android, hardened cold-boot recovery (`SavedConfigProvider` 63s retry + durable `devicePrefs` mirror), and refined `HeroGestureCard` status accuracy.
- Upgraded Automation with weekday schedules, post-unlock 5-second skippable catch-up countdowns, and single-task JSON import/export/clipboard sharing.

## 1.4.2 - 2026-12-25

- Added full English + Simplified Chinese language support with an in-app `GlideSelect` language switcher (`Follow System` / `简体中文` / `English`) and Android 13+ per-app language config (`locales_config.xml`).
- Localized the entire `automation/` module (Automation UI, floating recorder overlay, AutoX runner, and system-side engine messages) and added unit tests (`AppLanguageTest`, bilingual `AutomationTaskTest`).
- Upgraded GitHub Actions Android CI to Node 24-compatible actions and preinstalled runner SDK, and added automated tag-triggered signed GitHub Release publishing (`release.yml`).

## 1.4.1 - 2026-12-24

- Added physical card press motion (`PhysicalPressMotion`) with 0ms press haptics, continuous finger-follow 3D tilt, and a single expanding circular disc (fixing `DOWN` event cancellation inside `clickable`/`toggleable` cards).
- Added long-press-to-default elastic spring reset and directional low↔high numeric readout animations across all 26 settings sliders (`SettingSlider`).
- Added native Compose micro-interactions: `GlideSelect` / `GlideActionMenu`, `SquishSwitch`, `BellToggle` with semantic damped icon cues (`dampedIconCue`), and `SlidingSegmentedControl` replacing segmented button rows.
- Replaced `MediumTopAppBar` with pinned Material 3 `TopAppBar` featuring animated destination icon badges, folded secondary settings into expandable cards, and made pointer icons switch dynamically between Line Arrow (`NorthWest`) and Tracker (`RadioButtonChecked`).
- Adapted the Automation secondary screen UI across all engine, schedule, and step toggle states (including warning states and task-list quick switches) and fixed disabled switch double-alpha in `SettingSwitch`.
- Refined the top notification trigger overlay to a borderless feathered mist (removed the white pull-pill and hard rounded-box corners) across LSPosed overlay, Accessibility overlay, and Trigger previews.
- Fixed edge double-tap Recents detection across vertical zone boundaries, extended the second-tap hold window, added a 350ms anti-bounce cooldown, and moved `toggleRecentApps` IPC off the `IInputFilter` thread.

## 1.4.0 - 2026-12-24

- Redesigned the app with a Material 3 Expressive Bento Dashboard (no bottom navigation bar), M3 Shared-Axis page transitions, a dual-engine status/switch card (LSPosed vs Accessibility), and feathered mist trigger previews.
- Added a unified Android/Material haptics engine (`HapticEngine`) and shared physical pointer appear/dismiss motion (`OverlayMotion`).
- Updated Tracker + Cursor mode to spawn from the screen center with a subtle settling halo and shrink in place on cancel.
- Upgraded the top notification trigger overlay to a cached vertical feathered mist gradient with proximity preview and a centered pull-pill affordance.
- Added AutoX-style automation tasks with a unified floating recorder overlay supporting live touch recording (start/pause/resume/save) and visual tap/swipe/text pinpointing, humanized gesture paths, manual replay, and daily scheduling.
- Fixed LSPosed stopping after boot when system or OEM services replace `InputFilter` by chaining/wrapping external `IInputFilter` instances instead of being evicted.
- Replaced cross-process `SharedPreferences` status reads/writes with `SavedConfigProvider` IPC status reporting and `BOOT_COUNT`-based freshness checks.
- Fixed Accessibility mode edge overlay failures (removed stale boot-time pause, set edge gap to `0dp`, and added direct in-process config sync from `MainActivity`).

## 1.3.3 - 2026-09-11

- Fixed LSPosed enhanced mode restoring default gestures after reboot by reading the saved configuration through an app-owned, direct-boot-aware provider.
- Preserved the last valid runtime configuration when the app process is not ready yet, with retry on boot and unlock events.
- Fixed injected pointer taps waiting synchronously on the input thread, which could make a following system back, home, or recents gesture hang.
- Prevented deferred pointer clicks from firing after a new physical touch starts.
- Preserved the original `ACTION_DOWN` when replaying a held native gesture stream.
- Added regression tests and device validation steps for boot recovery and native gesture handoff.
- Replaced the README demo with a compact recording of the current app UI and removed obsolete duplicate media references.

## 1.3.2 - 2026-06-24

- Refined the Material 3 settings layout, especially the overview and trigger pages.
- Added the new image-only homepage demo GIF and updated the README preview.
- Improved Tracker + Cursor startup positioning so the cursor starts near the control source instead of jumping to a screen edge.
- Added finer 1dp control for the top notification hotspot height and pointer tap contact area.
- Added configurable top notification hotspot start/end percentages and aligned the runtime preview with the actual trigger area.
- Improved reboot recovery by syncing saved configuration into device-protected storage.

## 1.3.1 - 2026-06-15

- Removed the support/donation entry and QR code from the app.
- Enabled Material You dynamic color on Android 12 and newer.
- Reduced the adaptive app icon foreground size.
- Refined the overview status card to use Material 3 color roles.
- Formatted the Kotlin project with ktlint and added Compose-aware ktlint naming configuration.

## 1.1.1 - 2026-05-31

- Added boot/unlock/user-present config rebroadcasting so the LSPosed enhanced engine can recover its saved configuration after reboot.
- Added an explicit config sync when opening the app, making the LSPosed mode recover reliably without toggling the master switch.
- Refreshed the LSPosed runtime when the screen turns on or the user unlocks the device.
- Added GitHub topics for Accessibility/no-root discoverability.

## 1.1.0 - 2026-05-31

- Added Accessibility mode for no-root users, including one-hand line pointer and Tracker + Cursor.
- Added coexistence handling between Accessibility mode and LSPosed enhanced mode to avoid duplicate gesture processing.
- Added edge double-tap Recents support with a configurable double-tap wait time.
- Improved edge tap pass-through behavior to reduce conflicts with app edge buttons and system back gestures.
- Improved normal edge tap pass-through in both LSPosed and Accessibility modes so single taps are not swallowed by double-tap detection.
- Added notification shade trigger mode switching: pull down when the pointer touches the status bar, or pull down only after releasing on the status bar.
- Added clearer Standard vs LSPosed trigger previews and LSPosed-style edge preview when the enhanced module is detected.
- Added automatic setting persistence; changes are saved and broadcast immediately without a separate save button.
- Added a first-run quick-start guide and a reusable guide entry on the overview page.
- Refined the settings UI with bottom navigation, bilingual text, GitHub link, and clearer trigger/action pages.
- Kept the LSPosed enhanced path on InputFilter/system_server monitoring for lower conflict with normal touches.

## 1.0.4 - 2026-05-29

- Removed the bottom-edge action option to avoid conflict with Android system Home/Recents gestures.
- Action settings now focus on left and right edges only.

## 1.0.3 - 2026-05-29

- Implemented actions currently available in this release:
  - Edge swipe up: One-hand tap, Back, Home, or Recents.
  - Edge double tap: Recents.
- Removed unimplemented action rows from the action settings page.
- Removed the top-edge action option; action settings now focus on left, right, and bottom edges.
- Kept the gesture detector on the stable InputFilter-based path.

## 1.0.2 - 2026-05-29

- Emergency hotfix release.
- Restored the stable v1.0.1 input handling path.
- Removed the experimental all-action gesture detector build from the release path because it could cause high `system_server` CPU usage on real devices.

## 1.0.1 - 2026-05-28

- Added GPL-3.0 license.
- Added GitHub Actions release APK build.
- Added install and troubleshooting documentation.
- Added real-device screenshots to the project page.
- Removed non-download demo GIF from GitHub Release assets.
- Added local release signing support through ignored `signing.properties`.

## 1.0 - 2026-05-28

- Renamed the project to EdgeGesture.
- Added line arrow pointer mode.
- Added Tracker + Cursor mode.
- Added adjustable trigger area, control circle, pointer speed, smoothing, color, cancel timeout, and cancel distance.
- Added top-edge notification shade trigger and lightweight pre-animation.
- Added configuration import and export.
- Optimized overlay drawing to reduce unnecessary refreshes.
- Added a simple app icon and bilingual UI/README.
