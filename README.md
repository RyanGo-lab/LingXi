<p align="center">
  <img src="docs/gallery/banner.png" alt="聆汐 LingXi Banner" width="100%" />
</p>

<h1 align="center">聆汐 · LingXi</h1>

<p align="center">
  原生的 Android 本地音乐播放器 · Kotlin · Jetpack Compose · OpenGL ES 3.0 · Media3
</p>

<p align="center">
  <img src="https://img.shields.io/badge/version-1.3.0-4f7cff" alt="version 1.3.0" />
  <img src="https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-3ddc84" alt="Android 9+" />
  <img src="https://img.shields.io/badge/ABI-arm64--v8a-7a5af8" alt="arm64-v8a" />
  <img src="https://img.shields.io/badge/GLES-3.0-0ea5e9" alt="OpenGL ES 3.0" />
</p>

<p align="center"><a href="https://github.com/RyanGo-lab/LingXi/releases/download/v1.3.0/Lingxi-1.3.0-arm64-v8a-release.apk"><strong>下载 1.3.0 APK</strong></a>　·　<a href="docs/RELEASES.md">更新说明</a>　·　<a href="docs/BUILD.md">构建指南</a>　·　<a href="README.en.md">English</a></p>

---

**聆汐** 是一款 Android 本地音乐播放器。挑一首熟悉的歌，看看低音落下时，伙伴的鳍尖怎样点亮水面。

### 1.3.0 有什么新变化

**带着歌单搬家。** 导入 TXT、CSV、XLSX 或 M3U/M3U8，让聆汐在本地曲库查找对应歌曲。缺少的曲目可以稍后补齐。

**把封面选对。** 在线补全同时查询四个来源，按歌手、时长和发行版本筛选候选。自动整理跳过已有封面的歌，你也可以手动只换一张封面。

**切歌时，少调几次音量。** 按需分析曲库响度，配合 ReplayGain 缩小曲目间的音量差。桌面新增 4×2 小组件，播放、切歌、收藏都能直接操作。

[查看完整更新说明](docs/RELEASES.md) · [播放引擎与实测范围](docs/ENGINE-1.3.md)

<p align="center">
  <img src="docs/gallery/first-tide.png" width="31%" alt="初汐，熟悉的淡蓝首页" />
  <img src="docs/gallery/shallow.png" width="31%" alt="浅海，日光照进珊瑚之间" />
  <img src="docs/gallery/deep.png" width="31%" alt="深海，海豚与夜色中的微光" />
</p>
<p align="center"><b>初汐　　·　　浅海　　·　　深海</b></p>

### 同一首歌，三种光线

初次打开默认使用 **初汐**。在 **设置** 页的音乐伙伴下方可以切换 **初汐**、**浅海** 和 **深海**。初汐用轻柔的渐变与波纹代替海底大图，保留相同的布局、播放功能和伙伴互动。

![水母、幼鲸、海马与海豚](docs/gallery/ocean.png)

在浅海和深海，伙伴一直守在首页的玻璃边缘。轻点或双击，看水母收起伞缘、幼鲸摆鳍、海豚眨眼摆尾、海马抖动背鳍。手指落在水里，光会在落点亮起。音乐响起时，鼓点点亮玻璃边缘，持续音牵动斜射的光束，高音在珊瑚间闪烁。

**设置 → 互动与场景** 集中了触摸、音符、频谱、光影和气泡。播放视图、睡眠定时、歌词与译文可以直接在设置页调整。最近播放以完整封面展示，点封面进入播放页，点右下角按钮播放或暂停。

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

### 三种播放视图与双语歌词
- **伙伴 / 歌词 / 黑胶专辑**：留白处左右滑动切换视图，上下滑动切歌。
- **逐字扫色与整首校时**：主歌词按当前伙伴渐变实时扫色；支持纯文本「一句校整首」、逐行打点对齐与同步轴查询。
- **双语与字体**：内置霞鹜文楷（LXGW WenKai Lite Regular）与系统字体切换；优先读取自带双语与同目录中文旁挂 LRC/TXT。搜索时，同等匹配的结果优先选双语版。可合并同一结果中时间对应的中文轨道。一键刮削也会为已有外文原词查找双语版本，按原文配对。简体中文环境下 Android 10 及以上优先以简体显示中文歌词。整首没有配对译文时，可选 Google ML Kit 端侧翻译（首次下载模型需联网）。

### 十段均衡器与专业调音
- **可视化十段推子**：推子与波纹随播放频谱律动，触摸立即显示真实增益，支持十组听感预设及自定义配置保存。
- **声场与滤波**：提供立体声宽度、左右平衡、混响、前级、峰值保护及 PK / LSC / HSC 参数 EQ，支持 48 kHz 参考频响预览。

### 本地曲库与按需刮削
- **多目录授权与归并**：支持多授权目录扫描、同文件多入口去重归并（Room v3）、文件夹视图浏览，以及正序 / 倒序 / 固定随机排序记忆。
- **一键刮削**　从文件标签、视频标题和歌词头补齐曲目信息。联网时查询 Apple Music、MusicBrainz 和 Cover Art Archive 的发行信息或封面。歌词来自 LrcAPI、LRCLIB，也可手动查 VocaDB。自动跳过已有有效封面的曲目，优先处理缺歌名或歌手的歌曲，只补空缺。已有资料可通过单曲「在线补全」手动更改。自动更改只保存到曲库，可逐曲撤回。
- **按需写回**　从单曲管理或多选工具栏确认写入 MP3、FLAC。只写入非空资料和可用封面。系统可能要求确认或重新授权文件夹。写回会修改原文件，曲库撤回不会还原外部文件，重要原件请另行备份。

---

## 下载安装

[查看已发布版本](https://github.com/RyanGo-lab/LingXi/releases) · [1.3.0 升级与实测](docs/ENGINE-1.3.md)

- **安装包**：`Lingxi-1.3.0-arm64-v8a-release.apk`（仅 `arm64-v8a`，已启用 R8 代码裁剪与资源压缩）
- **系统要求**：Android 9.0 及以上（`minSdk 28` / `targetSdk 35`），支持 OpenGL ES 3.0，64 位 ARM 设备。
- **升级**　1.1.0 和 1.2.0 正式签名版可覆盖安装。测试签名包无法直接覆盖，卸载会清除应用内数据。请先看[安装与迁移说明](docs/RELEASES.md)。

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

没有提供正式签名配置时，Release 产物未签名。开发调试可使用 `:app:assembleDebug`。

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
- 当前 Release APK 仅包含 `arm64-v8a` 架构，不含 x86 模拟器与 32 位 `armeabi-v7a` 库。

---

## 许可与致谢

- 字体、开源依赖与可选在线服务声明见 [NOTICE.md](NOTICE.md)。
- Apache License 2.0 全文见 [LICENSE-APACHE-2.0.txt](LICENSE-APACHE-2.0.txt)。
- 霞鹜文楷字体许可（SIL OFL 1.1）全文见 [LICENSE-WENKAI-OFL.txt](LICENSE-WENKAI-OFL.txt)。
 
### 刮削与待核对

- 普通刮削不需要账户或密钥。先检查本地标签、旁挂文件和文件名。允许联网时，再按曲名、歌手、时长和版本匹配发行资料与歌词。单一来源繁忙会暂时跳过，其他来源继续。可选「只检查本地文件」或「扩大搜索范围」。
- 同名、版本冲突或资料不全的歌曲进入「待核对」。可人工检查、重试普通刮削或逐曲撤回。批量操作只更新应用内曲库。
- 在设置底部「高级 · 指纹补查」保存 AcoustID 应用密钥和服务要求的个人密钥。密钥通过 Android Keystore 加密保存在本机，可关闭自动补查或清除密钥。启用后，普通联网刮削对仍缺封面且歌名或歌手未知的未锁定歌曲发送音频指纹和时长，不上传音频。也可单独补查。长按曲库「待核对」标签可移出已有封面的记录，保留歌曲。
