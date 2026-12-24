<p align="center">
  <img src="docs/gallery/banner.png" alt="聆汐 Lingxi · 听见海的呼吸" width="100%">
</p>

<p align="center"><strong>把耳机戴好，去自己的曲库里潜一会儿。</strong></p>
<p align="center">聆汐是一款 Android 本地音乐播放器。你选一首歌，海里的光就有了节奏。</p>
<p align="center"><a href="docs/RELEASES.md"><strong>安装与升级</strong></a>　·　<a href="#listen">第一次听</a>　·　<a href="docs/BUILD.md">从源码构建</a>　·　<a href="README.en.md">English</a></p>

## 一首歌，两种光

首页是天亮前的浅蓝。点开水母，海面退到身后。低音推开伞缘，细小的亮点沿触须游走。切到黑胶，封面留在唱片旁边，指尖拖过波形，就能回到喜欢的那几秒。

[![从浅色首页到深海播放页，再到黑胶唱片](docs/gallery/showcase.png)](docs/gallery/showcase.png)

<p align="center"><a href="docs/gallery/home.png">晨光里的首页</a>　 ·　 <a href="docs/gallery/life.png">水母的舞台</a>　 ·　 <a href="docs/gallery/vinyl.png">黑胶与封套</a></p>

## 住在歌里的四位伙伴

[![水母 Lumi、幼鲸 Nami、流光海马 Liora 和海豚 Delfi](docs/gallery/ocean.png)](docs/gallery/ocean.png)

轻轻碰一下，或按住它，带它游到屏幕另一边。松手后，看它顺着惯性慢慢游回来。

默认的「音乐联动」跟随正在播放的声音。停下音乐，波形也会静下来。想让光自己流动，就在「音乐伙伴」里选「独立循环」。两种模式各自记住配色和律动幅度。

## 从一首歌，到一整间唱片室

<p align="center">
  <a href="docs/gallery/library.png"><img width="31%" src="docs/gallery/library.png" alt="按文件夹、歌手或歌名浏览本地曲库"></a>
  <a href="docs/gallery/equalizer.png"><img width="31%" src="docs/gallery/equalizer.png" alt="十段均衡器与听感预设"></a>
  <a href="docs/gallery/sea.png"><img width="31%" src="docs/gallery/sea.png" alt="流光海马与伙伴配色"></a>
</p>

**翻翻旧歌。** 在「文件夹」里找回按年份存下的专辑。点曲库右侧的图标，正序、倒序、随机依次切换。随机顺序会留下来，翻回去还能找到刚才那首。

**挑一种听感。** 在均衡器点当前预设名，听清唱可以试「清晰人声」，听独奏可以试「钢琴弦乐」。想自己调，还有十段均衡、参数均衡和 AutoEQ 导入。

**把歌词对准第一声。** 搜到合适的版本，点右侧图标就能选用。如果整首歌词都慢了半拍，选中一句，等歌手唱到句首时点「对齐此句」，再点「应用整首」。

<a name="listen"></a>

## 第一次听

1. 在仓库的 **Releases** 下载正式 APK。需要 Android 9 或更高版本、ARM64 和 OpenGL ES 3.0。用过测试版的朋友，请先看[换签与数据说明](docs/RELEASES.md)。
2. 打开 **设置 → 导入音乐 → 授权文件夹**，选一个放音乐的目录。聆汐会读取子目录，也会查找同名 LRC 和本地封面。
3. 选一首熟悉的歌。点开播放器，试试「伙伴」「歌词」和「黑胶」。关屏后音乐会继续播放。

<details>
<summary><strong>本地播放、联网功能与图片来源</strong></summary>

本地播放可以离线使用。在线补全会以歌名、歌手等资料检索，不上传原音频。翻译模型需要另行下载。详见[网络、素材与第三方声明](NOTICE.md)。

点击图片可以查看原图。界面由 Android 模拟环境渲染，伙伴由项目的 OpenGL ES 着色器离屏绘制，曲目、封面和播放状态为演示数据。

</details>

<details>
<summary><strong>给开发者</strong></summary>

[原生 Android 工程](android/) 使用 Kotlin、Jetpack Compose、Media3 和 Room。[伙伴原画](art/) 与 [动作和着色器](motion/) 随应用打包，请保留三个目录的相对位置。[构建指南](docs/BUILD.md) 包含测试命令、正式签名方式和主要代码入口。

</details>

---

<p align="center"><sub>聆汐　 ·　 L I N G X I　　／　　听见海的呼吸</sub></p>
