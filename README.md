<h1 align="center">聆汐 · LingXi</h1>

<p align="center">
  原生的 Android 本地音乐播放器 · Kotlin · Jetpack Compose · OpenGL ES 3.0 · Media3
</p>

<p align="center">
  <img src="https://img.shields.io/badge/version-1.3.0-4f7cff" alt="version 1.3.0" />
  <img src="https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-3ddc84" alt="Android 9+" />
  <img src="https://img.shields.io/badge/ABI-ARM%20%2B%20x86-7a5af8" alt="ARM and x86" />
  <img src="https://img.shields.io/badge/GLES-3.0%20optional-0ea5e9" alt="OpenGL ES 3.0" />
</p>

<p align="center"><a href="https://github.com/RyanGo-lab/LingXi/releases/download/v1.3.0-build22/01-Lingxi-1.3.0-Phone-Tablet-ARM64-64bit.apk"><strong>下载 1.3.0 · 主流手机 64 位</strong></a>　·　<a href="#下载安装">其他版本</a>　·　<a href="docs/RELEASES.md">更新说明</a>　·　<a href="docs/BUILD.md">构建指南</a>　·　<a href="README.en.md">English</a></p>

---

**聆汐** 是一款 Android 本地音乐播放器。鼓点落下，海豚身下的玻璃边缘亮起来。长音延续，水面投下的光束也跟着舒展。

## 1.3.0 · 同一首歌，三种光线

<p align="center">
  <img src="docs/gallery/deep.png" width="31%" alt="深海 · 海豚" />
  <img src="docs/gallery/shallow.png" width="31%" alt="浅海 · 水母" />
  <img src="docs/gallery/first-tide.png" width="31%" alt="初汐 · 水母" />
</p>
<p align="center"><b>深海　　·　　浅海　　·　　初汐</b></p>

**深海**用深蓝衬出海豚身上的流光，**浅海**让日光穿过珊瑚，**初汐**只留下轻柔的渐变和细波。三套主题共用相同的播放控件，在「设置 → 音乐伙伴」下方随时切换。

## 让画面跟着音乐呼吸

**画面随音乐起伏。** 轻点海豚，看它眨眼、摆尾。收起播放控件，海豚保持原有大小，回到画面中央。水面、光束和海底连成一幅完整的画面。

### 均衡器与播放引擎升级

**从一首熟悉的歌开始调音。** 听人声，试试「华语人声」，让歌声靠前，收一点齿音。换到「动感 DJ」，听鼓点和低音的变化。选择「纯音乐」，保留乐器之间的强弱对比。

**再细一点。** 十段均衡器可以直接调整各频段增益。打开精调，用参数 EQ 控制频率和带宽，再调节立体声宽度、混响和前级增益。1.3.0 改进了重采样和峰值保护，新增整曲响度分析，配合 ReplayGain 减少切歌时的音量落差。

[播放引擎与实测](docs/ENGINE-1.3.md) · [1.3.0 更新说明](docs/RELEASES.md)

![水母、幼鲸、海马与海豚](docs/gallery/ocean.png)

在浅海和深海，伙伴一直守在首页的玻璃边缘。轻点或双击，看水母收起伞缘、幼鲸摆鳍、海豚眨眼摆尾、海马抖动背鳍。手指落在水里，光会在落点亮起。音乐响起时，鼓点点亮玻璃边缘，持续音牵动斜射的光束，高音在珊瑚间闪烁。

**设置 → 互动与场景** 集中了触摸、音符、频谱、光影和气泡。播放视图、睡眠定时、歌词字体可以直接在设置页调整。最近播放以完整封面展示，点封面进入播放页，点右下角按钮播放或暂停。

[浅海设置](docs/gallery/reef-day.png) · [深海设置](docs/gallery/reef-night.png) · [海马播放页](docs/gallery/reef-life.png) · [更多界面](docs/gallery/board.png)

### 水面之下

在「伙伴」播放页轻点空白处，收起控制栏。海豚留在光束里，原先藏在进度条下的沙纹也露了出来。轻点右上角即可找回控制栏。

<p align="center">
  <img src="docs/gallery/reef-controls.png" width="31%" alt="浅海 · 海马配色" />
  <img src="docs/gallery/immersive.png" width="31%" alt="深海 · 全景播放" />
  <img src="docs/gallery/record.png" width="31%" alt="浅海 · 黑胶专辑" />
</p>

以上是用示例曲目生成的离线界面预览。伙伴由着色器单独渲染，图片不代表设备实测帧率。

## 曲库、均衡器与歌词

<p align="center">
  <img src="docs/gallery/day-library.png" width="31%" alt="浅海曲库" />
  <img src="docs/gallery/reef-eq.png" width="31%" alt="深海均衡器" />
  <img src="docs/gallery/words.png" width="31%" alt="浅海歌词" />
</p>

以上为示例曲库的离屏渲染，光影采用模拟音频特征。收起播放控件时，伙伴保持原有尺寸并移到画面中央。

## 核心特性

### 海洋伙伴与实时视觉
- **四位伙伴**　水母、幼鲸、海豚和流光海马 *Liora*，基于 `OpenGL ES 3.0` 与自定义顶点 / 片段着色器实时绘制。
- **音乐联动与互动**：支持「全谱流光」及多套渐变配色（黄绿互斥保护），也能根据封面取色或自定义高光。播放页可进入全屏沉浸，支持轻点回应、双击嬉游、长按拖动回弹及随乐吐音符。
- **折叠屏与性能控制**：折叠屏内屏按原尺寸绘制伙伴、单独降低柔光背景分辨率；网格跳过透明区域并内置运行统计与降帧策略。

### 三种播放视图
- **伙伴 / 歌词 / 黑胶专辑**：留白处左右滑动切换视图，上下滑动切歌。
- **逐字扫色与整首校时**：主歌词按当前伙伴渐变实时扫色；支持纯文本「一句校整首」、逐行打点对齐与同步轴查询。

### 十段均衡器与专业调音
- **听感预设**　华语人声、醇厚男声、清透女声、民谣弹唱、动感 DJ 和纯音乐。选好预设后，使用波形右侧的开关对比原声。
- **可视化十段推子**：推子与波纹随播放频谱律动，触摸立即显示真实增益，可保存自定义配置。
- **声场与滤波**：提供立体声宽度、左右平衡、混响、前级、峰值保护及 PK / LSC / HSC 参数 EQ，支持 48 kHz 参考频响预览。

### 本地曲库
- **多目录授权与归并**：支持多授权目录扫描、同文件多入口去重归并（Room v3）、文件夹视图浏览，以及正序 / 倒序 / 固定随机排序记忆。
- **按需写回**　从单曲管理或多选工具栏确认写入 MP3、FLAC。只写入非空资料和可用封面。系统可能要求确认或重新授权文件夹。写回会修改原文件，曲库撤回不会还原外部文件，重要原件请另行备份。

---

## 下载安装

[查看已发布版本](https://github.com/RyanGo-lab/LingXi/releases) · [1.3.0 升级与实测](docs/ENGINE-1.3.md)

**大多数人直接下载 01。** 三个版本的界面、音质和功能一致，选一个安装即可。

| 你的设备 | 点击下载 | 大小 |
| --- | --- | ---: |
| 近几年的安卓手机、折叠屏或平板 | **[01 主流手机版 · ARM64 64 位（推荐）](https://github.com/RyanGo-lab/LingXi/releases/download/v1.3.0-build22/01-Lingxi-1.3.0-Phone-Tablet-ARM64-64bit.apk)** | 52.22 MB |
| 系统仅支持 32 位 ARM 的手机或平板 | [02 旧设备版 · ARMv7 32 位](https://github.com/RyanGo-lab/LingXi/releases/download/v1.3.0-build22/02-Lingxi-1.3.0-Older-Phone-ARMv7-32bit.apk) | 47.06 MB |
| 电脑上的安卓模拟器，系统镜像为 x86 或 x86_64 | [03 模拟器版 · x86 32 位和 64 位](https://github.com/RyanGo-lab/LingXi/releases/download/v1.3.0-build22/03-Lingxi-1.3.0-PC-Android-Emulator-x86-32bit-64bit.apk) | 71.61 MB |

需 Android 9 或更高版本。华为设备需能安装 Android APK。已安装同签名旧版（含构建 21 通用版）可直接覆盖升级，无需卸载。

如果不确定选哪个，可在设备信息工具中查看「支持的 ABI」。含 `arm64-v8a` 选 01，只有 `armeabi-v7a` 等 32 位 ARM 架构选 02。模拟器使用 ARM 系统镜像时也按这个规则选。

## 从源码构建

### 环境要求
- JDK 17
- Android SDK Platform 35 / Build Tools 35.0.0
- Gradle 8.9 Wrapper（已内置 `android/gradlew` 与 `android/gradlew.bat`）

### 编译命令
保留 `android/` 与同级 `art/`、`motion/` 目录结构，在 `android/` 目录下执行：

```powershell
# Windows (PowerShell)
.\gradlew.bat --no-daemon :app:assembleDebug :app:testDebugUnitTest
```

```bash
# macOS / Linux
./gradlew --no-daemon :app:assembleDebug :app:testDebugUnitTest
```

### 正式版签名构建
`android/app/build.gradle` 从 `android/keystore.properties`（或环境变量 `LINGXI_KEYSTORE_PROPERTIES`）读取签名信息，切勿将私钥或密码提交至版本库。配置文件格式：

```properties
storeFile=/path/to/your-release.jks
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

配置完成后执行：

```powershell
.\gradlew.bat --no-daemon :app:assembleRelease
```

默认构建 ARM64 手机版。其他架构见[分包构建指南](docs/BUILD.md)。没有提供正式签名配置时，Release 产物未签名。开发调试可使用 `:app:assembleDebug`。

---

## 目录结构

```text
LingXi/
├── android/                  # 原生 Android 工程（Kotlin + Compose + Media3 + Room）
│   └── app/
│       ├── build.gradle
│       ├── proguard-rules.pro
│       └── src/
├── art/                      # 海洋伙伴透明插画资源
├── motion/                   # OpenGL ES 着色器与骨骼 / 配色参数
├── docs/gallery/             # README 展示图
├── LICENSE-APACHE-2.0.txt
├── LICENSE-WENKAI-OFL.txt
└── NOTICE.md
```

---

## 当前已知限制

- 已通过电脑端 Gradle 编译、JVM 单元测试、Compose/Robolectric 屏幕检查及 Release R8 构建与 Lint 校验；**长播稳定性、折叠屏高频切换温升、蓝牙断连、通知栏外观与 R8 运行时表现仍需在实体设备上进一步实测**。
- 整曲响度分析可在专业音频设置中手动启动。当前版本未提供 USB 独占输出。
- 完整伙伴光效使用 OpenGL ES 3.0。图形能力不足时自动切换到轻量绘制，保留游动和触摸。华为设备需支持 Android APK，不提供原生鸿蒙安装包。各厂商后台管理和蓝牙行为仍需分机型验证。

---

## 许可与致谢

- 字体、开源依赖与可选在线服务声明见 [NOTICE.md](NOTICE.md)。
- Apache License 2.0 全文见 [LICENSE-APACHE-2.0.txt](LICENSE-APACHE-2.0.txt)。
- 霞鹜文楷字体许可（SIL OFL 1.1）全文见 [LICENSE-WENKAI-OFL.txt](LICENSE-WENKAI-OFL.txt)。
