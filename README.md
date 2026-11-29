# 互传文件（PhoneShare）

一款只在局域网内工作的文件互传工具：安卓手机作为服务端开放指定目录，Windows 电脑用浏览器访问、上传和下载文件。不依赖云服务，不需要在电脑上安装任何软件。

## 功能

- 手机端选择若干目录作为“开放目录”，每个目录可单独设为只读或读写。
- 前台服务常驻，锁屏后仍可访问；显示访问网址和带令牌的二维码。
- 6 位访问密码登录，令牌可随时失效。
- 浏览器端：目录浏览、拖拽上传（支持整个文件夹）、下载、新建文件夹、重命名、删除。
- 上传显示进度并支持取消；传输记录在手机端可见。

## 构建（本机没有 Android 环境也能做）

工程已包含完整的 Gradle wrapper（`gradlew`、`gradlew.bat`、`gradle-wrapper.jar`），换一台机器不用重新生成。

### 方式一：本地 Android Studio（推荐）

1. 到 https://developer.android.com/studio 下载并安装 Android Studio（Hedgehog 或更新版本），安装包自带 JDK 17。
2. 打开本目录 `PhoneShare` 作为项目，按提示安装 Android SDK 34；首次同步会自动下载 Gradle 8.4 和依赖库。
3. 手机开启“开发者选项”和“USB 调试”，用数据线连接电脑。
4. 点击运行直接安装，或执行 `Build > Build Bundle(s) / APK(s) > Build APK(s)` 生成 APK 后自行侧载。

也可以不用 IDE，在本机 JDK 17 + Android SDK 就绪后运行：

```bash
set ANDROID_HOME=C:\Users\<用户名>\AppData\Local\Android\Sdk
set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr
gradlew.bat assembleDebug
```

产物在 `app\build\outputs\apk\debug\app-debug.apk`。

### 方式二：GitHub Actions 云端构建

无需在本机装 SDK：

1. 在本目录执行 `git init`，把代码推到自己的 GitHub 仓库（`main` 或 `master` 分支）。
2. 仓库已经包含 `.github/workflows/build-apk.yml`，push 后会自动触发构建。
3. 进入仓库的 `Actions` 页面，等任务完成后在 Artifacts 里下载 `phoneshare-debug-apk`。

也可以在 Actions 页面点 `Run workflow` 手动触发。

> 当前这台机器只有 Java 8，而 AGP 8.1.4 需要 JDK 17，因此源码未在此处编译成 APK。

## 使用

1. 手机和电脑连接到同一个 WiFi。
2. 在手机 App 中点击“添加共享目录”，选择要开放的文件夹（系统会授予持久访问权限）。
3. 点击“启动服务”，允许通知权限。
4. 电脑浏览器打开 App 显示的网址，或扫描二维码；输入手机屏幕上显示的 6 位密码。
5. 进入某个共享目录后即可上传、下载和管理文件。

如果电脑打不开页面：确认两端在同一 WiFi、手机未开 VPN 或网络加速、路由器没有开启 AP 隔离；必要时重启服务让 App 重新获取 IP。

## 安全说明

- 服务只监听手机的局域网地址，端口从 8080 开始尝试，被占用时自动向后顺延。
- 所有接口（除登录外）都需要令牌；重置密码会使已登录设备立即失效。
- 使用明文 HTTP，仅适用于可信的家用或办公局域网。不要在公共 WiFi 下开启服务。
- 二维码里包含访问令牌，不要随意分享截图。

## 当前边界

- 断点续传、批量打包 ZIP、电脑文件夹自动同步属于后续阶段，尚未实现。
- 上传采用单请求流式写入，不把整个文件读进内存；取消上传会回滚未完成的文件。
- 仅适配 Windows 浏览器（建议 Edge 或 Chrome），未针对手机浏览器做响应式优化。
