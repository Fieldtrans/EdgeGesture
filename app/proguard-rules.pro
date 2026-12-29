# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# Keep Xposed entry points and classes loaded inside system_server
-keep class com.example.edgegesture.MainHook { *; }
-keep class com.example.edgegesture.MainHook$* { *; }
-keep class com.example.edgegesture.GestureConfig { *; }
-keep class com.example.edgegesture.RuntimeGestureConfig { *; }
-keep class com.example.edgegesture.OneHandPointer { *; }
-keep class com.example.edgegesture.OneHandPointer$* { *; }
-keep class com.example.edgegesture.GestureActionDispatcher { *; }
-keep class com.example.edgegesture.ScrollActionEngine { *; }
-keep class com.example.edgegesture.ScrollActionEngine$* { *; }
-keep class com.example.edgegesture.EdgeGestureDetector { *; }
-keep class com.example.edgegesture.EdgeGestureDetector$* { *; }
-keep class com.example.edgegesture.EdgeFeedbackOverlay { *; }
-keep class com.example.edgegesture.EdgeFeedbackOverlay$* { *; }
-keep class com.example.edgegesture.PieAndSubGestureConfigKt { *; }
-keep class com.example.edgegesture.ShellCommandPreset { *; }
-keep class com.example.edgegesture.ShellCommandPreset$* { *; }
-keep class com.example.edgegesture.ShellCommandExecutor { *; }
-keep class com.example.edgegesture.ShellExecutionResult { *; }
-keep class com.example.edgegesture.PieSlot { *; }
-keep class com.example.edgegesture.PieMenuConfig { *; }
-keep class com.example.edgegesture.PieMenuConfig$* { *; }
-keep class com.example.edgegesture.SubGestureDirection { *; }
-keep class com.example.edgegesture.SubGestureDirections { *; }
-keep class com.example.edgegesture.SubGestureDirections$* { *; }
-keep class com.example.edgegesture.SubGestureConfig { *; }
-keep class com.example.edgegesture.SubGestureConfig$* { *; }
-keep class com.example.edgegesture.PieGeometry { *; }
-keep class com.example.edgegesture.PieGeometry$* { *; }
-keep class com.example.edgegesture.SubGestureTracker { *; }
-keep class com.example.edgegesture.PieMenuOverlayKt { *; }
-keep class com.example.edgegesture.M3OverlayPalette { *; }
-keep class com.example.edgegesture.M3ActionIcons { *; }
-keep class com.example.edgegesture.PieMenuController { *; }
-keep class com.example.edgegesture.PieMenuController$* { *; }
-keep class com.example.edgegesture.SubGestureHudOverlay { *; }
-keep class com.example.edgegesture.SubGestureHudOverlay$* { *; }
-keep class com.example.edgegesture.OverlayMotion { *; }
-keep class com.example.edgegesture.OverlayMotion$* { *; }
-keep class com.example.edgegesture.DeviceState { *; }
-keep class com.example.edgegesture.HapticEngine { *; }
-keep class com.example.edgegesture.HapticEngine$* { *; }
-keep class com.example.edgegesture.DebugLog { *; }
-keep class com.example.edgegesture.HookHealth { *; }
-keep class com.example.edgegesture.InputInjectionGuard { *; }
-keep class com.example.edgegesture.SavedConfigBroadcaster { *; }
-keep class com.example.edgegesture.SavedConfigProvider { *; }
-keep class com.example.edgegesture.ConfigBootReceiver { *; }
-keep class com.example.edgegesture.AccessibilityPointerController { *; }
-keep class com.example.edgegesture.EdgeAccessibilityService { *; }
-keep class com.example.edgegesture.AccessibilityActionDispatcher { *; }
-keep class com.example.edgegesture.SceneGuard { *; }
-keep class com.example.edgegesture.PointerDwellMachine { *; }
-keep class com.example.edgegesture.PointerDwellMachine$* { *; }
-keep class com.example.edgegesture.EdgeTileService { *; }
-keep class com.example.edgegesture.compat.VersionCompat { *; }
-keep class com.example.edgegesture.EdgeGestureApplication { *; }
-keep class com.example.edgegesture.logging.** { *; }
-keep class timber.log.** { *; }

# Keep only hook/IPC-facing automation classes so AutomationActivity Compose UI can shrink
-keep class com.example.edgegesture.automation.AutomationBridge { *; }
-keep class com.example.edgegesture.automation.AutomationEngine { *; }
-keep class com.example.edgegesture.automation.AutomationEngine$* { *; }
-keep class com.example.edgegesture.automation.AutomationIndicator { *; }
-keep class com.example.edgegesture.automation.AutomationIndicator$* { *; }
-keep class com.example.edgegesture.automation.AutomationStore { *; }
-keep class com.example.edgegesture.automation.AutomationTask { *; }
-keep class com.example.edgegesture.automation.AutomationStep { *; }
-keep class com.example.edgegesture.automation.TouchPoint { *; }
-keep class com.example.edgegesture.automation.AutomationTouchGate { *; }
-keep class com.example.edgegesture.automation.HumanizedGestureGenerator { *; }
-keep class com.example.edgegesture.automation.HumanizedGestureGenerator$* { *; }

# Keep enums
-keepclassmembers enum * { *; }

# Keep JSON serialization fields
-keepclassmembers class com.example.edgegesture.data.model.SettingsState { *; }

# Keep line numbers for crash reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# R8 optimizations
-dontusemixedcaseclassnames
-allowaccessmodification
-repackageclasses ''
