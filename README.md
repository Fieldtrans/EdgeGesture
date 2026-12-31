# EdgeGesture

[![Release](https://img.shields.io/badge/release-v1.7.5-555555)](https://github.com/Fieldtrans/EdgeGesture/releases/latest)
[![Android CI](https://github.com/Fieldtrans/EdgeGesture/actions/workflows/android.yml/badge.svg)](https://github.com/Fieldtrans/EdgeGesture/actions/workflows/android.yml)
[![Download APK](https://img.shields.io/badge/download-APK-555555)](https://github.com/Fieldtrans/EdgeGesture/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Fieldtrans/EdgeGesture/total?label=downloads)](https://github.com/Fieldtrans/EdgeGesture/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![LSPosed](https://img.shields.io/badge/LSPosed-module-6f42c1)](https://github.com/LSPosed/LSPosed)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

**语言 / Language:** 中文 | [English](#english)

[下载 APK](https://github.com/Fieldtrans/EdgeGesture/releases/latest) | [安装指南](docs/INSTALL.zh-CN.md) | [自动化指南](docs/AUTOMATION.zh-CN.md) | [排错指南](docs/TROUBLESHOOTING.zh-CN.md) | [更新日志](CHANGELOG.md)

EdgeGesture 是一款面向大屏 Android 手机的单手边缘手势与轻量自动化工具，帮助你轻松操作屏幕上方或远处区域。应用采用 **免 Root 无障碍模式** 与 **Root + LSPosed 增强模式** 双引擎架构，支持 Android 8.0+（`minSdk 26`，`compileSdk 36` / Android 16）。

<p align="center">
  <img src="docs/media/demo-zh.gif" alt="EdgeGesture 功能演示：直线箭头、悬停蓄力拖拽、摇杆光标与三段边缘手势" width="840" />
</p>

## 双引擎对比

| 对比项 | 免 Root 无障碍模式 | Root + LSPosed 增强模式 |
| --- | --- | --- |
| 权限要求 | 无需 Root，开启系统无障碍服务即可 | 需要 Root 并启用 LSPosed（推荐作用域：Android 系统/框架） |
| 输入路径 | 无障碍服务边缘触发层 + 手势注入 | Hook `system_server` 输入过滤器（`IInputFilter`） |
| 悬浮层占用 | 仅左右/顶部触发条 + 指针显示层 | 无透明全屏触摸层，视觉 Overlay 不拦截触摸 |
| 边缘手势 | 5 种（上滑 / 下滑 / 内滑 / 双击 / 长按）+ 左右三段 + 底部三段（默认关） | 5 种（上滑 / 下滑 / 内滑 / 双击 / 长按）+ 左右三段 + 底部三段（默认关） |
| 防误触与截图 | 横屏暂停、按需键盘暂停（`TYPE_INPUT_METHOD`）、黑名单 | 横屏暂停、按需键盘暂停（系统 IME 状态）、黑名单、`ScreenshotHelper` 截图 |
| 诊断日志 | Timber 双进程滚动日志 + 应用内「诊断日志」面板 | `XposedBridge.log` + `logcat` 镜像 + 防抖 IPC 汇总至「诊断日志」 |
| 自动化能力 | AutoX（找字点击、自动关弹窗、刷视频循环、签到结果校验）+ 悬浮标点 | 系统级实时触摸录制/回放 + 结合无障碍执行 AutoX 复合步骤 |
| 重启要求 | 无需重启，开启即用 | 首次启用或更新模块后需重启手机 |

当两种模式同时开启时，LSPosed 增强模式会自动优先接管输入并暂停无障碍触摸层，避免重复触发。

## 手势与功能速查表

| 模块 | 支持内容 / 交互 | 默认状态与说明 |
| --- | --- | --- |
| 5 种边缘手势 | `上滑`、`下滑`、`内滑`、`双击`、`长按`（底部支持 `上滑` / `双击` / `长按`） | 左右边缘可独立设置垂直范围与「上 / 中 / 下」三段动作；可选启用**底部三段**（`下左 / 下中 / 下右`，默认仅「下左上滑」呼出单手指针，下中留空避让小白条） |
| 17+ 种绑定动作 | 无动作、单手点击屏幕、**Pie 扇形菜单**、**子手势（二段转向）**、返回、主屏幕、最近任务、上一个应用、**滚动到顶部 / 滚动到底部**、通知栏、快捷设置、截屏、锁屏、分屏、**切换小窗**、打开自动化（及直接运行指定自动化任务或**自定义 Shell / `su` 指令**） | `上滑` / `下滑` / `内滑` / `长按` 均可绑全部动作；**`双击` 同样支持 `Pie 扇形菜单`、`滚动到顶部/底部`、`切换小窗` 与 `Shell` 指令**（LSPosed 与无障碍模式均支持双击第一击防穿透拦截，适配 HyperOS 4 分屏与小窗切换） |
| Pie 扇形菜单 & 子手势 | 磨砂液态玻璃圆形底座 + 欠阻尼弹簧回弹（`3–8` 槽位，支持常用应用、Google M3 Rounded 系统图标、自动化任务与 **Shell 指令**）+ 二段四向子手势（`上 / 下 / 内 / 外`，含 45° 斜角防误触死区、粘性切换与**左/右 × 上中下独立分区配置**） | Pie 支持自定义不透明度（`25%–100%`）、底座大小（`36–76dp`）、扇形展开大小（`110–230dp`）、中心取消区与 M3/RGB（含 `#RRGGBB` 色号输入）配色；子手势支持按左右边缘与上中下三段独立定义四向转向、界面缩放（`75%–145%`）与步进距离（`28–120dp`），面板实时显示自定义 Shell 名称，双引擎通用 |
| Shell 指令库 | 自定义 `sh` / `su`（Root）命令库（最多 64 条），内置 20 个常用开关/媒体/系统模板与应用内试跑回显 | 可直接绑定至任意边缘手势、Pie 槽位（`Shell` 分类）与子手势四向；通过受保护 IPC 在应用进程内安全异步执行（15 秒超时），外部 JSON 导入自动清除 Root 标记 |
| 滑动 / 双击总开关 | 动作页支持**左右独立**开关 `滑动手势` 与 `双击手势` | 全新安装默认关闭；从 v1.4.2 或旧开发版升级且已有非 `none` 动作时，v3 一次性自动迁移会保留原配置 |
| 单手指针与悬停圆环 | **直线箭头**与 **Tracker + Cursor 摇杆光标**；松手点击、停顿蓄力圆环（长按 / 长按并拖动） | 蓄力时长 `350–1500ms`（默认 `750ms`）可调；内置防误触静默前摇、速度自适应平滑滤波、增益缩放抖动容差与圆环锚定锁定；LSPosed 主屏幕/最近任务支持**模拟底部上滑原生跟手动画** |
| 场景防误触与隐藏 | 横屏自动暂停、**键盘弹出暂停**、可搜索应用黑名单、**在最近任务中隐藏** | **键盘弹出暂停默认关闭**；首页「系统与快捷」支持一键在最近任务列表中隐藏 EdgeGesture |
| 诊断与日志 | Timber `5.0.1` 双进程滚动日志（`2 × 256KB`）+ 首页底部「诊断日志」面板 | 提供引擎/开关实时健康提示、详细手势追踪开关、按级别筛选、复制诊断报告与 SAF 导出 `.txt` |
| 自动化与磁贴 | AutoX 悬浮标点/滑动/文本录制 + LSPosed 实时触摸录制（**叠加十字坐标准星** + 音量键模拟点击/保存 + **系统返回录制与纯 LSPosed 原生回放**）+ 支持**无应用空白任务**；控制中心快捷磁贴 | 支持按星期定时、锁屏错过后解锁 5 秒可跳过补跑倒计时、单任务 JSON 导入/导出；Android 13+ 支持一键请求添加磁贴 |

## 核心特性

- **单手指针与悬停进阶操作**：支持 **直线箭头** 与 **Tracker + Cursor 摇杆光标** 两种模式；松手即点，并支持悬停蓄力长按与远程拖拽/滑动（可切换「关闭 / 停顿长按 / 停顿长按并拖动」，蓄力时长 `350–1500ms` 可调、默认 `750ms`，带静默前摇、径向蓄力进度环与拖拽轨迹箭头）。
- **扩展系统动作与四边雾气预览**：左右边缘与可选底部三段（`下左 / 下中 / 下右`）支持单手点击、返回、主页、最近任务、切换上一个应用、下拉通知栏、快捷设置、截图、锁屏、分屏、打开自动化页或直接运行指定自动化任务；LSPosed 模式触发主屏幕/最近任务可实时映射为底部上滑原生跟手动画；触发页与动作页均提供无硬边纯羽化雾气三机预览与实时分段高亮。
- **场景防误触与快捷磁贴**：支持横屏自动暂停、可搜索的应用黑名单，以及系统下拉控制中心「边缘手势」快捷磁贴（Android 13+ 支持一键请求添加）。
- **AutoX + 触摸录制自动化**：提供可拖动悬浮标点/滑动/文本录制器（免 Root）与 LSPosed 实时触摸录制；支持找字点击、自动关弹窗、拟人化刷视频循环与文本校验；支持按星期定时（每天 / 工作日 / 周末 / 自定义）、锁屏错过后解锁 5 秒可跳过补跑倒计时，以及单任务 JSON 导入/导出/剪贴板分享。
- **Material 3 Expressive Bento 界面与中英双语**：内置统一触感反馈（`HapticEngine`）、卡片物理按压动效、全滑块 `-1 / +1` 步进微调（支持长按连发）与长按弹性重置、RGB `#RRGGBB` 色号直输，全面支持简体中文与 English（应用内切换「跟随系统 / 简体中文 / English」，兼容 Android 13+ 应用级语言）。

## 安装与上手

1. 前往 [Releases](https://github.com/Fieldtrans/EdgeGesture/releases/latest) 下载最新版 APK 并安装。
2. **免 Root 使用**：打开 EdgeGesture，在首页**双引擎状态/切换卡片**中点击前往系统无障碍设置并启用 EdgeGesture。
3. **LSPosed 增强使用**：在 LSPosed 中启用 EdgeGesture，勾选带推荐标记的 **Android 系统/框架** 作用域后重启手机。
4. 打开首页顶部的**总开关**启用边缘手势。所有设置修改后均会自动保存并实时生效，无需手动点击保存按钮。

如遇无响应问题，请参阅 [安装指南](docs/INSTALL.zh-CN.md)、[自动化指南](docs/AUTOMATION.zh-CN.md) 与 [排错指南](docs/TROUBLESHOOTING.zh-CN.md)。

## 编译与验证

需要 **JDK 21** 与 Android SDK（API 36）。

```bash
# 代码规范检查、单元测试与 Release 构建
./gradlew :app:ktlintCheck :app:testDebugUnitTest :app:assembleRelease
```

Release APK 输出位置：

```text
app/build/outputs/apk/release/EdgeGesture-v1.7.5.apk
```

更多文档与发布流程请查看 [文档目录](docs/README.md) 与 [更新日志](CHANGELOG.md)。

> **安全提示**：LSPosed 增强模式会 hook `system_server` 的输入处理逻辑，请谨慎使用，并在测试自定义构建前保留可恢复手段。

开源协议：[GPL-3.0](LICENSE)。

---

## English

**Language / 语言:** [中文](#edgegesture) | English

[Download APK](https://github.com/Fieldtrans/EdgeGesture/releases/latest) | [Docs](docs/README.md) | [Install Guide](docs/INSTALL.zh-CN.md) | [Automation Guide](docs/AUTOMATION.zh-CN.md) | [Troubleshooting](docs/TROUBLESHOOTING.zh-CN.md) | [Changelog](CHANGELOG.md)

EdgeGesture is a one-handed edge gesture and lightweight automation utility for large Android phones. It ships with a dual-engine architecture—**No-Root Accessibility** and **Root + LSPosed Enhanced**—supporting Android 8.0+ (`minSdk 26`, `compileSdk 36` / Android 16).

<p align="center">
  <img src="docs/media/demo-en.gif" alt="EdgeGesture demo: Line Arrow, Dwell Charging Ring & Remote Drag, Tracker + Cursor Top Mist, and 3-Zone Edge Gestures" width="840" />
</p>

## Dual-Engine Comparison

| Item | No-Root Accessibility | Root + LSPosed Enhanced |
| --- | --- | --- |
| Requirements | No root; enable Accessibility service | Root + LSPosed (scope: Android System Framework) |
| Input Path | Accessibility edge trigger strip + gesture dispatch | Hooks `system_server` `IInputFilter` |
| Overlay Footprint | Lightweight edge/top trigger strip + pointer visual | No transparent full-screen touch layer; visuals do not consume touches |
| Edge Gestures | 5 (`Swipe Up / Down / In / Double-Tap / Long-Press`) + Side & Bottom 3-Zone (opt-in) | 5 (`Swipe Up / Down / In / Double-Tap / Long-Press`) + Side & Bottom 3-Zone (opt-in) |
| Guards & Screenshot | Landscape pause, opt-in Keyboard pause (`TYPE_INPUT_METHOD`), blacklist | Landscape pause, opt-in Keyboard pause (system IME visibility), blacklist, `ScreenshotHelper` |
| Diagnostics | Timber rolling logs + in-app Diagnostics sheet | `XposedBridge.log` + `logcat` mirror + debounced IPC into Diagnostics sheet |
| Automation | AutoX (Find & Tap, popup dismissal, video feed loop, text check) + floating pin recorder | Live system touch recording/replay + Accessibility AutoX step support |
| Reboot Required | No | Yes, after first enable or module update |

When both engines are enabled, LSPosed Enhanced automatically takes priority and pauses the Accessibility touch layer to prevent duplicate triggers.

## Gesture & Feature Matrix

| Area | Capabilities | Defaults & Notes |
| --- | --- | --- |
| 5 Edge Gestures | `Swipe Up`, `Swipe Down`, `Swipe In`, `Double-Tap`, `Long-Press` (Bottom: `Swipe Up / Double-Tap / Long-Press`) | Independent Left/Right vertical ranges + optional Top/Mid/Bottom 3-zone actions; opt-in **Bottom 3-Zone** (`Bottom Left / Center / Right`, defaulting only Bottom Left Swipe Up to One-hand Tap) |
| 17+ Bindable Actions | None, One-hand Tap, **Pie Radial Menu**, **Sub-Gestures (2-Stage Turns)**, Back, Home, Recents, Last App, **Scroll to Top / Scroll to Bottom**, Notifications, Quick Settings, Screenshot, Lock Screen, Split Screen, **Small Window**, Open Automation (plus saved Automation Tasks & **Custom Shell / `su` Commands**) | Swipe Up/Down/In & Long-Press support all actions; **Double-Tap also supports Pie Radial Menu, Scroll Top/Bottom, Small Window & Shell Commands** (with first-tap pass-through interception across both engines and HyperOS 4 Split/Freeform support) |
| Pie Menu & Sub-Gestures | Frosted liquid-glass circular pin bases with elastic spring bounce (`3–8` slots for Apps, official Google M3 Rounded system icons, Automation Tasks, and **Shell Commands**) + 4-way 2-stage Sub-Gestures (`Up / Down / Inward / Outward`) with 45° diagonal dead-zone, sticky hysteresis, and **per-edge / per-zone overrides** | Pie supports customizable opacity (`25%–100%`), base size (`36–76dp`), spread radius (`110–230dp`), cancel zone, and M3/RGB (with `#RRGGBB` hex input) colors; Sub-Gestures support independent Left/Right × Top/Mid/Bottom turns, HUD scaling (`75%–145%`) & turn distance (`28–120dp`), with live custom Shell names across both engines |
| Shell Command Library | Custom `sh` / `su` (Root) command library (up to 64 commands) with 20 curated built-in templates and in-app Test Run output preview | Bindable to any edge gesture, Pie slot (`Shell` tab), or 4-way Sub-Gesture; executes asynchronously inside the app process via UID-guarded IPC (`15s` timeout) and strips `useRoot` on external JSON import |
| Swipe / Double-Tap Switches | **Independent Left / Right** toggles for Swipe Gestures and Double-Tap | Fresh installs start OFF; one-time v3 upgrade migration preserves pre-existing non-`none` actions from v1.4.2 / earlier builds |
| Pointer & Dwell Ring | **Line Arrow** & **Tracker + Cursor**; release-to-tap plus hover dwell charging ring (Long-Press / Long-Press & Drag) | `350–1500ms` (default `750ms`) dwell time, silent pre-reveal grace, velocity-aware smoothing, gain-scaled jitter tolerance, anchored lock ring, and **live bottom-swipe native animations** for Home/Recents in LSPosed |
| Scene Guard & Recents | Pause in Landscape, **Pause on Keyboard**, searchable App Blacklist, **Hide from Recents** | **Pause on Keyboard defaults to OFF**; toggle Hide from Recents in Overview → System & Controls |
| Diagnostics & Logs | Timber `5.0.1` dual-process rolling logs (`2 × 256KB`) + in-app Diagnostics sheet | Live health summary & warnings, verbose gesture trace toggle, level filters, copy full report, and SAF `.txt` export |
| Automation & Tile | AutoX floating pin/swipe/text recorder + LSPosed live recording (**overlaid Crosshair reticle**, Volume Up/Down sim-tap & save, **Back recording & LSPosed-native playback**) + **app-less blank tasks**; Quick Settings tile | Weekday schedules, post-unlock 5s skippable catch-up countdown, JSON task share/import, Android 13+ one-tap tile prompt |

## Key Features

- **One-Hand Pointer & Dwell Actions**: Both **Line Arrow** and **Tracker + Cursor** support release-to-tap plus hover dwell long-press and remote drag/swipe (`Off` / `Dwell Long Press` / `Dwell Long Press & Drag`, `350–1500ms` configurable hold time, default `750ms`, silent pre-reveal grace, radial charge arc, and drag trajectory arrow).
- **Expanded Actions & Borderless Mist Previews**: Map left/right edges and optional Bottom 3-Zone (`Bottom Left / Center / Right`) to One-hand Tap, Back, Home, Recents, Last App, Notification Shade, Quick Settings, Screenshot, Lock Screen, Split Screen, Open Automation, or Run a saved Automation Task; live bottom-swipe native animation bridge for Home/Recents in LSPosed; pure feathered-mist 3-phone preview (`Side` | `Top` | `Bottom`) and live focus-highlighted mist overlay on both Trigger and Action pages.
- **Scene Guard & Quick Settings Tile**: Landscape auto-pause, searchable per-app blacklist, and a system Quick Settings tile (one-tap add prompt on Android 13+).
- **AutoX + Touch Recording Automation**: Floating draggable pin/swipe/text recorder overlay (rootless) plus LSPosed live touch recording; Find & Tap, Auto Popup Dismissal, Humanized Video Feed Loop, and Text Verification; weekday schedules (Daily / Weekdays / Weekends / custom days), post-unlock 5-second skippable catch-up countdown, and single-task JSON import/export/clipboard sharing.
- **Material 3 Expressive Bento UI & Bilingual Support**: Tactile haptics (`HapticEngine`), physical card press motion, `-1 / +1` fine-adjustment steppers (with press-and-hold auto-repeat) and elastic long-press-to-default on all sliders, `#RRGGBB` hex color input for Pie & Pointer RGB pickers, and full Simplified Chinese & English support (`Follow System` / `简体中文` / `English`, including Android 13+ per-app language).

## Installation

1. Download and install the latest APK from [Releases](https://github.com/Fieldtrans/EdgeGesture/releases/latest).
2. **No-Root mode**: Open EdgeGesture, use the **Dual-Engine** card on the home dashboard to open Android Accessibility settings, and enable EdgeGesture.
3. **LSPosed Enhanced mode**: Enable EdgeGesture in LSPosed, select the recommended **Android System / Framework** scope, and reboot.
4. Turn on the **Hero master switch** at the top of the home screen. All settings save automatically and take effect immediately—no manual save step is needed.

See [Install Guide](docs/INSTALL.zh-CN.md), [Automation Guide](docs/AUTOMATION.zh-CN.md), and [Troubleshooting](docs/TROUBLESHOOTING.zh-CN.md) for detailed instructions.

## Build & Verification

Requires **JDK 21** and Android SDK (API 36).

```bash
./gradlew :app:ktlintCheck :app:testDebugUnitTest :app:assembleRelease
```

Release APK output:

```text
app/build/outputs/apk/release/EdgeGesture-v1.7.5.apk
```

> **Safety Notice**: The LSPosed enhanced engine hooks input handling inside `system_server`. Use it carefully and keep a working recovery path before testing custom builds.

License: [GPL-3.0](LICENSE).
