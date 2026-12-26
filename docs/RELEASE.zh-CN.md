# EdgeGesture 发布流程

## 1. 更新版本号与文档

在 `app/build.gradle.kts` 中更新：

```kotlin
versionCode = 23
versionName = "1.6.0"
```

同时更新以下文件：

- `CHANGELOG.md`
- `README.md`（徽章版本号与 APK 输出文件名）

## 2. 发布路径（双路径）

项目支持 **GitHub Actions 自动签名发布**（推荐）与 **本地签名构建** 两条路径，环境均使用 **JDK 21**。

### 路径 A：GitHub Actions 自动签名发布（推荐）

仓库中的 `.github/workflows/release.yml` 会在推送 `v*` 标签时自动完成验证、签名构建、校验与 Release 发布。

需在仓库 **Settings → Secrets and variables → Actions** 中提前配置以下 4 个 Secrets：

- `EDGEGESTURE_KEYSTORE_BASE64`（正式 `.jks` 签名文件的 Base64 编码）
- `EDGEGESTURE_STORE_PASSWORD`
- `EDGEGESTURE_KEY_ALIAS`
- `EDGEGESTURE_KEY_PASSWORD`

发布命令：

```bash
git add .
git commit -m "Release EdgeGesture 1.6.0"
git tag -a v1.6.0 -m "EdgeGesture 1.6.0"
git push origin main --tags
```

工作流会自动运行：

1. `./gradlew :app:ktlintCheck :app:testDebugUnitTest :app:assembleRelease`
2. 使用 `apksigner verify --print-certs` 验证签名并计算 SHA-256
3. 创建或更新对应 tag 的 GitHub Release，并上传 `EdgeGesture-v<versionName>.apk` 与校验信息

### 路径 B：本地签名构建

正式签名文件不会提交到 GitHub。本地构建需准备：

```text
signing.properties
release-signing/edgegesture-release.jks
```

`signing.properties` 格式：

```properties
EDGEGESTURE_STORE_FILE=release-signing/edgegesture-release.jks
EDGEGESTURE_STORE_PASSWORD=你的密码
EDGEGESTURE_KEY_ALIAS=edgegesture
EDGEGESTURE_KEY_PASSWORD=你的密码
```

> 若本地不存在 `signing.properties`，Gradle 会回退到 debug 签名（仅用于本地调试，勿用于正式发布）。

在 **JDK 21** 环境下执行校验与构建：

```bash
./gradlew :app:ktlintCheck :app:testDebugUnitTest :app:assembleRelease
```

输出位置：

```text
app/build/outputs/apk/release/EdgeGesture-v1.6.0.apk
```

验证签名：

```bash
apksigner verify --print-certs app/build/outputs/apk/release/EdgeGesture-v1.6.0.apk
```

确认输出证书主体为正式签名（`CN=EdgeGesture`），再手动上传 APK 至 GitHub Release。

## 3. 发布附件约定

GitHub Release 附件仅上传签名后的 Release APK，不附带测试文件或临时媒体素材。
