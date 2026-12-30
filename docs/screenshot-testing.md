# Android 截图验证

Beacon 的 Android 页面可以在 JVM 中通过 Roborazzi + Robolectric 渲染为 PNG，用于没有模拟器或真机的环境做布局自验。它补充 [前端规范](../FRONTEND_GUIDELINES.md) 的设备验收，不能代替模拟器和小米真机确认。

## 常用命令

在 `android/` 目录执行：

```bash
# 只运行截图用例并输出 PNG
./gradlew :app:recordRoborazziDebug --tests 'io.github.beacon.app.screenshot.*'

# 使用已记录的 PNG 做本地比对（可选）
./gradlew :app:verifyRoborazziDebug --tests 'io.github.beacon.app.screenshot.*'
```

普通 `./gradlew :app:testDebugUnitTest` 会执行这些用例，但不记录或比对图片。PNG 输出在 `android/app/build/outputs/roborazzi/`，属于构建产物，不提交仓库；需要长期保留的 QA 截图按目录规范放入本地 `artifacts/`。

`arm-01` 主机没有 JDK，使用 `android-dev` 容器构建。宿主机提供 `android-run`，会自动挂载项目目录并复用 Gradle/Maven 缓存：

```bash
android-run /root/projects/beacon/android ./gradlew :app:recordRoborazziDebug --tests 'io.github.beacon.app.screenshot.*'
```

## 现有测试

- `SmokeScreenshotTest`：最小冒烟，确认 Robolectric/Roborazzi 链路可用。
- `MessagesPageScreenshotTest`：`MessagesPage` 的 `MIUIX` 与 `MATERIAL3` 各一张，使用脱敏假消息，不依赖应用图标。

## 新增页面截图

在 `android/app/src/test/java/io/github/beacon/app/screenshot/` 新建用例，至少包含：

- `@RunWith(RobolectricTestRunner::class)`
- `@GraphicsMode(GraphicsMode.Mode.NATIVE)`：缺少它时位图渲染不正确
- `@Config(sdk = [35], qualifiers = "w411dp-h891dp")`：固定屏幕尺寸

用 `createComposeRule()` 加载页面，外层使用 `BeaconTheme` 覆盖两种 UI 风格；数据全部使用合成状态，时间、加载和动画保持稳定，避免每次截图不同。页面需要的回调传空 lambda 即可。最后调用 `composeRule.onRoot().captureRoboImage()`，再打开输出 PNG 检查布局、溢出、配色和双风格；只渲染传入的 Composable，整屏需要连外层容器一起传入。

## 依赖与 ARM64 注意事项

- 版本固定为 Roborazzi `1.84.0`、Robolectric `4.18.1`，测试依赖与 `unitTests.isIncludeAndroidResources = true` 在 [app/build.gradle.kts](../android/app/build.gradle.kts) 和 [libs.versions.toml](../android/gradle/libs.versions.toml) 中维护。
- ARM64 主机上 Google 提供的 `aapt2` 不能运行。`android-dev` 镜像已替换为 Commit451 的 arm64 构建工具，并通过服务器专用的 Gradle override 指向 `/opt/arm-tools/aapt2`；不要把这个路径写进仓库的 `gradle.properties`。
- `arm-01` 没有 `/dev/kvm`，无法运行 Android 模拟器；Paparazzi 的 layoutlib 也只有 x86_64 版本，因此这里使用 Roborazzi。
- 当前用法是生成图片供人工检查，不提交基线图。以后如需引入基线比对，必须在同一架构上录制和验证，并先固定所有时间等不确定因素。
