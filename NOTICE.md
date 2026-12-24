# 聆汐的素材与数据来源

## 界面、图像与字体

- 水母和幼鲸来自项目原始美术。流光海马和海豚参考同一组玻璃材质，使用图像生成工具制作。造型的变形、分区着色与光照由程序实时计算。
- 字体使用 [霞鹜文楷 Lite](https://github.com/lxgw/LxgwWenKai-Lite)，见 [SIL Open Font License 1.1](LICENSE-WENKAI-OFL.txt)。
- 展示图取自 Android 界面模拟渲染和本项目的 OpenGL ES 离屏绘制。演示曲库采用示例名称和图形封面。测试目录下的合成音频与封面用于验证标签和文件读取，不打入安装包。

## 组件

构建使用 Gradle、Kotlin、Android Gradle Plugin 和 KSP。应用使用 AndroidX、Jetpack Compose、Media3、Room、OkHttp 和 Kotlin 协程等组件，版本见 [构建脚本](android/app/build.gradle)。仓库保留 [Apache License 2.0](LICENSE-APACHE-2.0.txt) 文本。翻译功能使用 [Google ML Kit](https://developers.google.com/ml-kit/terms)，按其条款使用。第三方许可证仅适用于对应组件。项目源码和美术尚未另行声明统一的再分发许可。

## 网络与曲库

播放本地文件可离线进行。启用在线补全、手动检索或下载翻译模型时需要网络。检索会用到歌名、歌手、专辑等信息，图片可能由返回的图片主机提供。资料检索不会上传音频文件。

- [LrcAPI](https://github.com/HisAtri/LrcApi) 与 [LRCLIB](https://lrclib.net/docs) 提供歌词或资料检索。
- 备用来源包括 [MusicBrainz](https://musicbrainz.org/) 和 [Cover Art Archive](https://coverartarchive.org/)。使用 MusicBrainz 选项时，填写的联系邮箱可作为请求标识发送给该服务。
- 外部服务有各自的可用范围、限流和使用条款。封面、歌词及曲目信息的权利归各自权利人。请仅处理有权使用的文件。

