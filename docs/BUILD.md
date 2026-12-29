# 从源码构建

准备 JDK 17、Android SDK Platform 35、Build Tools 35.0.0。设置 JAVA_HOME 和 ANDROID_HOME，或在 android/local.properties 中配置 SDK 路径。首次同步需要能访问 Gradle、Google Maven 和 Maven Central。

克隆整个仓库，用 Android Studio 打开 android 目录。art 和 motion 由 app 模块从仓库根目录读取，不能单独拷贝 android 构建。

## 开发与验证

在仓库根目录执行以下 PowerShell 命令。macOS 或 Linux 将 .\gradlew.bat 换成 ./gradlew。

```powershell
cd android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat -PdeviceCheck :app:testDebugUnitTest --tests "*ScreenCheck*"
```

第二条 Gradle 命令运行 Robolectric 界面验证，可能需要下载 Android 系统组件。它不能替代真机 GPU、音频路由和折叠切换测试。

## 正式构建

发布者应管理固定密钥。用环境变量 LINGXI_KEYSTORE_PROPERTIES 指向仓库外的私有 properties 文件。需要 storeFile、storePassword、keyAlias 和 keyPassword 四个字段。storeFile 建议用绝对路径，Windows 路径用正斜杠。仓库不含官方私钥。

```powershell
.\gradlew.bat :app:assembleRelease :app:testReleaseUnitTest :app:lintRelease
```

输出位于 android/app/build/outputs/apk/release/。没有配置密钥时生成未签名包，不能直接安装或作为官方发行包分发。正式变体启用 R8 和资源收缩，默认仅打包 arm64-v8a。务必核验签名和版本，私下留存对应的 mapping.txt 供崩溃定位。

## 分包构建和检查

在 `android` 目录运行。每次构建都会写入同一个输出路径，切换架构前请先复制成不同文件。调试版仍包含四种架构。

| Gradle 参数 | 设备 | APK 内含 ABI |
| --- | --- | --- |
| `-PlingxiTarget=arm64`（默认） | 主流手机和平板 | arm64-v8a |
| `-PlingxiTarget=arm32` | 32 位手机和平板 | armeabi-v7a |
| `-PlingxiTarget=emulator` | x86 安卓模拟器 | x86、x86_64 |

仓库已包含四种架构的指纹库。需要重编时，在 Windows 设置 `ANDROID_NDK_HOME` 指向完整的 NDK r27d，在仓库根目录用 PowerShell 7 运行 `./android/app/native/build.ps1`，再构建 APK。

在 `android` 目录运行以下检查。Python 3 脚本校验各架构原生库清单、ELF 机器类型、64 位加载段对齐和指纹 JNI 入口。后两条命令使用 Android Build Tools 35。

```powershell
$apk = "app/build/outputs/apk/release/app-release.apk"
$target = "arm64"  # 可改为 arm32 或 emulator
.\gradlew.bat "-PlingxiTarget=$target" :app:assembleRelease
python app/native/check_apk.py $apk --target $target
zipalign -c -P 16 4 $apk
apksigner verify --print-certs $apk
```

## 代码入口

- [播放服务](../android/app/src/main/java/app/lingxi/Playback.kt) 和 [音频分析](../android/app/src/main/java/app/lingxi/Signal.kt)
- [伙伴渲染](../android/app/src/main/java/app/lingxi/Ocean.kt)、[网格](../android/app/src/main/java/app/lingxi/PetMesh.kt) 和 [帧节奏](../android/app/src/main/java/app/lingxi/MotionBudget.kt)
- [曲库](../android/app/src/main/java/app/lingxi/Manage.kt)、[歌词检索](../android/app/src/main/java/app/lingxi/LyricSearch.kt) 和 [均衡器](../android/app/src/main/java/app/lingxi/EqualizerPage.kt)

