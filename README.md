# 腕上截图 (WearScreenshot)

One-tap screenshot utility for the Chinese **OPPO Watch X** (ColorOS Watch, Android 11, non-Wear-OS).

给国行 OPPO Watch X 用的一键截图小工具：把 app 绑定到表冠快捷启动，按表冠即可全屏截图并保存到手表相册，同时显示一个短暂的提示。当前版本 1.1（versionCode 2）。

## 功能

- 启动即截图，截的是按下表冠前屏幕上的画面
- 保存为 `Pictures/Screenshots/Screenshot_yyyyMMdd_HHmmss.png`
- 启动器有两个入口：
  - 「腕上截图」：透明启动、立即截图（表冠/快捷键绑定用这个）
  - 「截图管理」：2×2 相册网格，一屏四张，单击放大，长按删除
- 无障碍悬浮提示「已保存截图」（ColorOS 会拦截后台 Toast，因此使用悬浮层）
- 无需 root、无需每次授权、无界面闪烁
- 受保护窗口（FLAG_SECURE）不会保存黑图，会提示「受保护内容无法截图」

## 原理

- 一个透明的启动 Activity，不绘制任何内容，也不显示启动预览窗口，保证上一屏仍然可见
- 已启用的 `AccessibilityService` 调用 Android 11（API 30）的 `takeScreenshot()`，把 `HardwareBuffer` 转成 `Bitmap`
- 通过 `MediaStore` 写入公共图片目录
- 用 `TYPE_ACCESSIBILITY_OVERLAY` 显示提示，避免后台 Toast 被系统拦截
- 相册入口使用独立的 `taskAffinity`，从其他应用按表冠截图时不会被相册任务带偏

## 环境

- Android 11 / API 30 及以上
- 已在国行 OPPO Watch X（OPWW234，ColorOS Watch 6.0，466×466 圆屏）实测
- 非 Wear OS 版本；海外版 Wear OS 4 不适用

## 构建

需要 JDK 17+ 和 Android SDK（compileSdk 34）。`local.properties` 里的 SDK 路径由 Android Studio 或你手动配置。

```bash
./gradlew assembleDebug
```

Debug APK 输出在 `app/build/outputs/apk/debug/app-debug.apk`。

Release 构建：

```bash
./gradlew assembleRelease
```

Release APK 输出在 `app/build/outputs/apk/release/app-release.apk`。仓库不包含签名密钥；如需签名，在项目根目录创建 `keystore.properties`（已 gitignore）：

```properties
storeFile=/absolute/path/to/release.p12
storePassword=...
keyAlias=...
keyPassword=...
```

没有该文件时 release 包不会被签名，仍可正常编译。

## 安装与启用

1. 手表开启开发者选项和 USB 调试，连接电脑（OPPO Watch X 可通过充电底座 + USB）。
2. 安装：

   ```bash
   adb install -r app-debug.apk
   ```

3. 启用无障碍服务（一次性，重启后保留）：

   ```bash
   adb shell settings put secure enabled_accessibility_services com.wanqiu.watchshot/com.wanqiu.watchshot.ShotAccessibilityService
   ```

   ```bash
   adb shell settings put secure accessibility_enabled 1
   ```

   执行前可先查看原值，避免覆盖其他无障碍服务：

   ```bash
   adb shell settings get secure enabled_accessibility_services
   ```

4. 在手表「设置 → 按键/快捷操作」里把「腕上截图」绑定到表冠快捷启动。

## 使用

### 快捷截图

从任意界面按表冠，看到「已保存截图」即可。取图：

```bash
adb pull /sdcard/Pictures/Screenshots
```

### 截图管理

在手表启动器打开「截图管理」：

- 2×2 网格，一屏四张，上下滑动浏览
- 单击缩略图进入全屏预览，点任意位置返回
- 长按缩略图删除；本应用创建的截图直接删除，其他来源的截图会走系统删除确认

首次打开相册会请求媒体读取/写入权限（ColorOS 会显示自己的权限对话框），允许后可以管理 `Pictures/Screenshots` 下的全部截图。截图本身不需要该权限。

## 调整

- 截图时机由 `ShotAccessibilityService.CAPTURE_DELAY_MS` 控制（默认 200ms）。如果截到启动动画，调大；如果截到的不是原画面，调小。
- 受保护窗口（FLAG_SECURE，例如支付或锁屏界面）不会保存黑图，会提示「受保护内容无法截图」。
- 调试包内含 `SecureTestActivity`（红色 FLAG_SECURE 页面），可用 `adb shell am start -n com.wanqiu.watchshot/.SecureTestActivity` 验证受保护内容提示。
- 快速连按有 800ms 防抖，系统截图接口本身也有约 333ms 的限频。

## 免责声明

非 OPPO 官方项目。侧载第三方应用有风险，请自行评估；本项目仅用于个人手表截图。

## License

MIT
