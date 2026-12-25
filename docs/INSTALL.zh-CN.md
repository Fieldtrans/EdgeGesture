# EdgeGesture 安装指南

## 准备条件

- 系统版本：Android 8.0–16（`minSdk 26`，`compileSdk 36`）。
- **免 Root 无障碍模式**：无需 Root，开启 EdgeGesture 系统无障碍服务即可。
- **LSPosed 增强模式**：需要手机已 Root，并安装启用 LSPosed。

## 免 Root 无障碍模式

1. 在 [GitHub Releases](https://github.com/Fieldtrans/EdgeGesture/releases/latest) 下载最新版 APK 并安装。
2. 打开 EdgeGesture。
3. 在首页**双引擎状态/切换卡片**中点击进入无障碍设置。
4. 在系统无障碍服务列表中启用 EdgeGesture。
5. 回到 EdgeGesture，打开首页顶部的**「边缘手势」总开关**。
6. 按需在指针页选择**直线箭头**或**摇杆光标（Tracker + Cursor）**模式。所有设置修改后均会自动保存并实时生效，无需手动点击保存。

## LSPosed 增强模式

1. 在 [GitHub Releases](https://github.com/Fieldtrans/EdgeGesture/releases/latest) 下载最新版 APK 并安装。
2. 打开 LSPosed 管理器，在模块列表中启用 EdgeGesture。
3. 进入作用域设置，勾选带推荐标记的 **Android 系统/框架**。
4. 重启手机。
5. 打开 EdgeGesture，确认首页**双引擎状态/切换卡片**显示 LSPosed 已连接/运行中。
6. 打开首页顶部的**「边缘手势」总开关**。所有设置自动保存并实时生效。

> 当 LSPosed 增强模式与无障碍模式同时启用时，LSPosed 会优先接管输入并自动暂停无障碍触摸层，避免重复触发。

## 快捷磁贴与双语切换

- **控制中心快捷磁贴**：可在首页相关卡片中一键将「边缘手势」磁贴添加到系统下拉控制中心（Android 13+ 支持系统弹窗一键添加；旧版本可下拉控制中心手动编辑添加），随时快速开关边缘手势。
- **中英双语切换**：应用内支持切换 **「跟随系统 / 简体中文 / English」**，同时兼容 Android 13+ 系统设置中的应用级语言选项。

## 推荐首次设置

- **触发边缘宽度**：先使用默认值，适应后再微调。
- **指针模式与灵敏度**：默认手感适合大多数大屏手机，控制圆先保持可见以便熟悉操作区域。
- **取消范围**：先保留默认值，降低误触概率。
- **场景防误触**：建议按需开启「横屏自动暂停」并在「应用黑名单」中勾选游戏或全屏视频应用。

## 检查是否成功

- **免 Root 模式**：系统无障碍服务已开启，首页总开关已打开，从左右边缘上划即可调出指针或执行动作。
- **LSPosed 增强模式**：首页双引擎卡片显示 LSPosed 运行中，边缘上划响应流畅，LSPosed 日志中可搜索到 `EdgeGesture`。

## 更新版本

通常可以直接覆盖安装新版 APK。

注意：`v1.0.1` 起使用正式 release 签名。若手机上仍安装着 `v1.0` 或更早的 debug 签名包，无法覆盖安装时请先卸载旧版本再安装新版。

更新后建议：

1. 使用 LSPosed 增强模式的用户，在覆盖安装后**重启一次手机**，确保 `system_server` 加载新版本代码。
2. 打开 EdgeGesture 确认首页总开关与双引擎状态正常（已保存配置会自动保留，无需重新保存）。

## 卸载

1. 在 LSPosed 中禁用 EdgeGesture（如曾启用增强模式）并重启手机。
2. 在系统无障碍设置中关闭 EdgeGesture。
3. 卸载 EdgeGesture App。
