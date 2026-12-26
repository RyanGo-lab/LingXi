# 来源与许可说明（NOTICE）

## 开源组件

- **LXGW WenKai Lite Regular**（歌词字体）：遵循 [SIL Open Font License 1.1](https://github.com/lxgw/LxgwWenKai-Lite)，全文见 `LICENSE-WENKAI-OFL.txt`，APK 内随附 `res/raw/wenkai_license.txt`。
- **AndroidX / Compose / Media3 / Room / Window / OkHttp / Kotlin Coroutines / Material Icons**：主要组件遵循 [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)，全文见 `LICENSE-APACHE-2.0.txt`。
- **Google ML Kit Translate `17.0.3`**：用于设备端外语歌词翻译，受 [ML Kit 使用条款](https://developers.google.com/ml-kit/terms) 与 [翻译归属要求](https://cloud.google.com/translate/attribution) 约束。应用以本地模型处理文本，首次下载语言模型需联网。
- **JUnit `4.13.2`**（仅测试）：遵循 [EPL 1.0](https://www.eclipse.org/legal/epl-v10.html)。

## 可选在线资料服务

仅在用户主动发起搜索、查同步轴或开始一键刮削时按需请求，**不会上传原始音频文件**：

- 默认来源：[LrcAPI 公开接口](https://github.com/HisAtri/LrcApi/blob/main/README.md) 与 [LRCLIB](https://lrclib.net/docs)（无需注册或填写邮箱）。
- 手动选用来源：[VocaDB](https://vocadb.net/)（适合合成歌声曲目）、[MusicBrainz](https://musicbrainz.org/doc/MusicBrainz_API/FAQ) 与 [Cover Art Archive](https://musicbrainz.org/doc/Cover_Art_Archive/API)（MusicBrainz 仅在手动请求时将用户填写的联系邮箱放入 `User-Agent`）。

第三方服务可能限流或变更，获取到的歌词、封面与元数据权利归原权利人所有。

## 美术与演示资源

- `art/` 中的伙伴透明插画、`motion/` 着色器与参数文件以及 `docs/gallery/` 展示图均为本项目配套素材。
- `docs/gallery/` 中的演示界面使用原创示例曲目，不包含私人曲库或通知内容。
- 单元测试资源中的音频片段为合成测试音与自写文本，不随应用预置到正式曲库中。

- 1.2.0 的浅海、深海、玻璃水纹与备用风景图由生成式图像工具为本项目制作。界面预览使用示例资料和离屏渲染的伙伴。
