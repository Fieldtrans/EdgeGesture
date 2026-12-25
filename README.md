# EdgeGesture

[![Release](https://img.shields.io/badge/release-v1.4.2-555555)](https://github.com/Fieldtrans/EdgeGesture/releases/latest)
[![Android CI](https://github.com/Fieldtrans/EdgeGesture/actions/workflows/android.yml/badge.svg)](https://github.com/Fieldtrans/EdgeGesture/actions/workflows/android.yml)
[![Download APK](https://img.shields.io/badge/download-APK-555555)](https://github.com/Fieldtrans/EdgeGesture/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Fieldtrans/EdgeGesture/total?label=downloads)](https://github.com/Fieldtrans/EdgeGesture/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![LSPosed](https://img.shields.io/badge/LSPosed-module-6f42c1)](https://github.com/LSPosed/LSPosed)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

**语言 / Language:** 中文 | [English](#english)

[下载 APK](https://github.com/Fieldtrans/EdgeGesture/releases/latest) | [文档目录](docs/README.md) | [安装指南](docs/INSTALL.zh-CN.md) | [排错指南](docs/TROUBLESHOOTING.zh-CN.md)

EdgeGesture 是一个单手边缘手势工具，用来解决大屏手机单手点不到屏幕上方或远处区域的问题。它支持免 Root 的无障碍模式，也支持 LSPosed/Xposed 增强模式。

![EdgeGesture 演示](docs/edgegesture-homepage-demo.gif)


## 功能亮点

- 从边缘上划或双击触发丰富系统动作：单手点击、返回、主页、最近任务、切换上一个应用、下拉通知栏、快捷设置、截图、锁屏、分屏、打开自动化页或直接运行指定自动化任务。
- 支持左右边缘独立垂直触发范围，并可选开启每条边缘「上 / 中 / 下」三段独立动作。
- 支持免 Root 无障碍模式，也支持 Root + LSPosed 增强模式。
- 直线箭头模式与 Tracker + Cursor 摇杆光标模式，均支持悬停蓄力长按与远程拖拽/滑动（可切换关闭 / 仅长按 / 长按+拖拽，并可调蓄力时长）。
- 场景防误触与快捷开关：横屏自动暂停、按应用配置黑名单，并提供系统控制中心快捷设置磁贴（Quick Settings Tile）。
- 自动化增强：支持按星期几定时（每天 / 工作日 / 周末 / 自定义）、锁屏解锁后 5 秒可跳过补跑倒计时，以及单任务 JSON 导入/导出/剪贴板分享。
- 完整中英双语界面：应用内可切换「跟随系统 / 简体中文 / English」，并支持 Android 13+ 应用级语言设置。
- 双击等待时间可调，方便在点击穿透速度和双击识别稳定性之间取舍。
- 可调触发区域、控制圆、指针速度、平滑度、颜色、取消时间和取消距离。
- 支持顶部触发通知栏下拉，并带轻量无框羽化预动画。
- 支持全局配置导入和导出。

## 使用要求

- 普通模式：无需 Root，需要开启 EdgeGesture 无障碍服务。
- 增强模式：需要 Root，并安装启用 LSPosed。
- 支持 Android 8.0+ (API 26+)，目标 Android 16 (API 36)。
- 使用 LSPosed 增强模式时，推荐作用域会标记 Android 系统/框架。

## 安装方法

1. 在 [Releases](https://github.com/Fieldtrans/EdgeGesture/releases/latest) 下载最新版 APK。
2. 安装 APK。
3. 免 Root 使用：打开 EdgeGesture，进入系统无障碍设置并启用 EdgeGesture。
4. LSPosed 增强使用：在 LSPosed 中启用 EdgeGesture，并勾选带推荐标记的 Android 系统/框架作用域。
5. 使用 LSPosed 增强模式时，重启手机。
6. 打开 EdgeGesture，启用你需要的手势模式并保存配置。

如果手势没有反应，请在 LSPosed 日志中搜索 `EdgeGesture`。

更详细的步骤见 [安装指南](docs/INSTALL.zh-CN.md) 和 [排错指南](docs/TROUBLESHOOTING.zh-CN.md)。

### 直线箭头

从右侧边缘上划后出现绿色箭头。拇指只需要在小范围里移动，箭头会映射到更大的屏幕范围。松手后点击箭头尖所在位置。

### Tracker + Cursor

从右侧边缘上划后出现摇杆球和光标。通过摇杆区域控制光标移动，松手时如果不在取消圆内，就会执行点击。

## 编译

```bash
# 构建 Release 版本
./gradlew :app:assembleRelease

# 运行测试
./gradlew test

# 代码质量检查
./gradlew detekt ktlintCheck
```

Release APK 输出位置：

```text
app/build/outputs/apk/release/EdgeGesture-v1.4.2.apk
```

开发者请参考 [文档目录](docs/README.md)。

## 当前状态

`v1.4.2` 在 `v1.4.1` Bento 仪表盘、物理卡片微交互与双引擎架构基础上，补齐了以下核心能力：

- **单手指针进阶操作**：直线箭头与 Tracker + Cursor 模式均支持悬停蓄力长按与锁定起点后的远程拖拽/滑动（含蓄力进度环与轨迹箭头提示）。
- **场景防误触与快捷磁贴**：新增横屏自动暂停、可搜索的应用黑名单，以及系统控制中心快捷设置磁贴（Android 13+ 支持一键请求添加）。
- **扩展系统动作与分区触发**：动作扩展至返回、主页、最近任务、上一个应用、通知栏、快捷设置、截图、锁屏、分屏、打开自动化与运行指定自动化任务；支持左右独立垂直触发区间与可选「上 / 中 / 下」三段独立动作。
- **自动化调度与分享**：支持星期掩码定时（每天 / 工作日 / 周末 / 自定义）、锁屏错过后解锁 5 秒倒计时补跑（可点击跳过），以及单任务 JSON 导入/导出/剪贴板分享；使用方法与限制见 [自动化指南](docs/AUTOMATION.zh-CN.md)。
- **双语支持**：全面支持简体中文与 English（应用内「跟随系统 / 简体中文 / English」切换，兼容 Android 13+ 应用级语言）。

当前版本：`1.4.2`。

详见 [更新日志](CHANGELOG.md) 和 [文档目录](docs/README.md)。

该模块会 hook `system_server` 的输入处理逻辑，请谨慎使用，并在测试自定义版本前保留可恢复手段。

开源协议：[GPL-3.0](LICENSE)。

## English

**Language / 语言:** [中文](#edgegesture) | English

[Download APK](https://github.com/Fieldtrans/EdgeGesture/releases/latest) | [Docs](docs/README.md) | [Install Guide](docs/INSTALL.zh-CN.md) | [Troubleshooting](docs/TROUBLESHOOTING.zh-CN.md)

One-handed edge gestures for large phones. EdgeGesture helps you tap hard-to-reach areas of the screen and supports both a no-root Accessibility mode and an LSPosed/Xposed enhanced mode.

## Highlights

- Edge swipe up and double tap support expanded actions: One-hand Tap, Back, Home, Recents, Last App, Notification Shade, Quick Settings, Screenshot, Lock Screen, Split Screen, Open Automation, or Run a specific Automation Task.
- Independent Left/Right vertical trigger ranges with optional Top / Mid / Bottom 3-zone actions per edge.
- Supports no-root Accessibility mode and Root + LSPosed enhanced mode.
- Line Arrow and Tracker + Cursor modes with pointer dwell long-press and remote drag/swipe (selectable Off / Long Press / Long Press + Drag, with adjustable hold duration).
- Scene guard and Quick Settings tile: landscape auto-pause, searchable per-app blacklist, and a control center Quick Settings tile.
- Automation upgrades: weekday schedules (Daily / Weekdays / Weekends / custom days), post-unlock 5-second catch-up countdown with Skip, and single-task JSON import/export/clipboard sharing.
- Full bilingual English and Simplified Chinese UI (`Follow System` / `简体中文` / `English`), including Android 13+ per-app language support.
- Configurable double-tap wait time for balancing tap pass-through latency and double-tap recognition.
- Adjustable trigger area, control circle, pointer speed, smoothing, color, cancel timeout, and cancel distance.
- Top notification shade trigger with a borderless feathered mist pre-animation.
- Global configuration import and export.
- No transparent full-screen touch layer in the enhanced path; the visual overlay does not consume touches.

## Requirements

- Standard mode: no root required, but the EdgeGesture Accessibility service must be enabled.
- Enhanced mode: rooted Android device with LSPosed installed and enabled.
- Android 16 / API 36 target build.
- For enhanced mode, LSPosed marks Android system/framework as the recommended scope.

## Installation

1. Download the latest APK from [Releases](https://github.com/Fieldtrans/EdgeGesture/releases/latest).
2. Install the APK.
3. For no-root use, open EdgeGesture, go to Android Accessibility settings, and enable EdgeGesture.
4. For LSPosed enhanced use, enable EdgeGesture in LSPosed and select the recommended Android system/framework scope.
5. Reboot the phone when using LSPosed enhanced mode.
6. Open EdgeGesture, enable the gesture mode you want, and save the config.

If gestures do not respond, open LSPosed logs and search for `EdgeGesture`.

For detailed setup and troubleshooting, see [安装指南](docs/INSTALL.zh-CN.md) and [排错指南](docs/TROUBLESHOOTING.zh-CN.md).

### Line Pointer

Swipe up from the right edge to show a green arrow. Move your thumb inside a small control area; the arrow maps that movement to a larger screen range. Releasing taps at the arrow tip.

### Tracker + Cursor

Swipe up to show a tracker ball and cursor. Move the tracker in a joystick-like area to control the cursor. Releasing outside the cancel circle performs a tap.

## Build

```bash
./gradlew :app:assembleRelease
```

Release APK output:

```text
app/build/outputs/apk/release/EdgeGesture-v1.4.2.apk
```

## Status

`v1.4.2` builds on `v1.4.1`'s Bento dashboard, tactile micro-interactions, and dual-engine architecture with:

- **Advanced Pointer Actions**: Pointer dwell long-press and remote drag/swipe for both Line Arrow and Tracker + Cursor modes (with radial charge ring and drag trajectory arrow feedback).
- **Scene Guard & Quick Settings Tile**: Landscape auto-pause, searchable per-app blacklist, and a system Quick Settings tile (with one-tap add prompt on Android 13+).
- **Expanded Actions & Zoned Triggers**: Back, Home, Recents, Last App, Notification Shade, Quick Settings, Screenshot, Lock Screen, Split Screen, Open Automation, and direct Automation Task triggers; independent Left/Right vertical trigger bounds and optional Top / Mid / Bottom 3-zone actions.
- **Automation Scheduling & Sharing**: Weekday schedules (Daily / Weekdays / Weekends / custom days), post-unlock 5s catch-up countdown with Skip, and single-task JSON import/export/clipboard sharing.
- **Bilingual Support**: English and Simplified Chinese (`Follow System` / `简体中文` / `English`, plus Android 13+ per-app language config).

Current version: `1.4.2`.

This module hooks input handling inside `system_server`. Use it carefully and keep a working recovery path before testing custom builds.

License: [GPL-3.0](LICENSE).

## Contributors

See [CONTRIBUTORS.md](CONTRIBUTORS.md).
