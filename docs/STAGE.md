# 聆汐 1.2.0 · 音箱适配与专业调音

## 怎么用

在原来的均衡器开启听感预设。流行歌曲先选「华语人声」，节奏音乐选「动感 DJ」。使用琉璃 4 播放后，原来的专业音频页可以看到蓝牙设备和实际处理。保留原声、已保存的设置和原有界面布局。以前已保存为普通手动均衡的配置不会被自动改写，重新选择一次听感预设即可使用。

## 本轮改动

- **琉璃 4**　按系统报告的设备名识别 HK Aura Studio 4 或 Harman Kardon Aura Studio 4。排除音箱的耳机曲线匹配。对持续且占主导的低音做左右联动的缓慢衰减，低音量下关闭这层额外衰减。音量分档有回差，避免在边界反复切换。「纯音乐」跳过分频动态和音箱收窄。未测量房间频响。
- **细调与保存**　在十段预设上调整增益、前级、声场等会保留原预设的动态处理。设备适配以差值叠加。换听感预设保留当前 ReplayGain 模式。改成独立参数均衡、导入滤波器、重置仍可走独立手动配置。曲目和设备绑定优先于自动耳机曲线。
- **频响与留余量**　原有频响预览计入当前路由的静态滤波和已匹配的耳机校正。余量基于相同滤波链计算，保存时只修改前级。预览不包含随时间变化的动态处理、曲目增益、系统混音或音箱自身处理。
- **精度和过载**　对带正增益、扩宽或混响的专业配置，开启限幅时在末级使用四相插值估算峰值并联动左右声道。平直配置仍可透明通过。32 位整数 PCM 进入专业链时保留双精度至均衡和交叉渐变结束。相同采样率、声道数且连续的输入可以复用滤波历史。
- **重采样**　预设自动模式、常速、浮点、无需首尾修剪，且唯一外部输出是已识别的琉璃 4，系统两项采样率查询均为 48 kHz 时，对 88.2、96、176.4、192 kHz 输入使用多相窗函数重采样。44.1 kHz 音源不在应用内升频。按音轨配置时的输出判断，切换设备后可能在下一次音轨配置时生效。

## 验证范围

- 192 项 JVM 测试通过，含新增 8 项，发布版静态检查 0 错误、33 条警告。版本名 1.2.0，内部版本号 19。
- 合成信号在分频动态模块中单独对比。大音量档 75 Hz、峰值 0.84、持续 600 毫秒，琉璃 4 分支比普通蓝牙分支后半段低约 0.73 dB。相同条件 20 毫秒短音和 1200 Hz 对照没有额外衰减。数据不代表卧室实际声压。
- 荣耀 PTP-AN10 连接琉璃 4，独立测试包使用相同播放器源码与合成音源，播放器音量为零。系统报告 A2DP、SBC 44.1 kHz 双声道，应用的浮点输出不代表蓝牙无损。测试不含主观听感、麦克风声学测量或与 Poweramp 的等响盲听。
- 六种预设、微调后保存重载、原声、64 段手动均衡、变速、兼容、混合采样率及短时快速切换共 13 组完成，播放器均未报告缓冲欠载。快切测试在约 4 秒内连续播放 8 段合成 FLAC，测试程序写入 140 次预设和增益变化，音频端按缓冲区合并。没有模拟界面手势。
- 较长的静音循环有三次在系统冻结测试进程后手动停止，未计为通过。未验证正式版长时锁屏播放稳定性。
- 正式包签名及 16 KB 对齐检查通过，覆盖安装后冷启动状态正常。手机 APK 与交付包 SHA-256 一致。未更改系统音量，未清除应用数据。

## 实机静音测试摘录

```text
rate96000mode2= pop BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 96000 Hz · 2 声道 · 16 bit -> 96000 Hz · 2 声道 · 16 bit (原音 · 跳过调音) pos=2001 index=0 underruns=0
rate96000mode3= pop BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 96000 Hz · 2 声道 · 24 bit -> 96000 Hz · 2 声道 · 16 bit (TPDF 降位 · 变速) pos=2001 index=0 underruns=0
rate96000mode4= pop BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 96000 Hz · 2 声道 · 24 bit -> 96000 Hz · 2 声道 · Float32 (浮点调音 · 浮点输出) pos=2005 index=0 underruns=0
rate44100mode5= pop BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 192000 Hz · 2 声道 · 24 bit -> 192000 Hz · 2 声道 · Float32 (原音 · 浮点输出) pos=505 index=3 underruns=0
rate48000mode6= pop BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 48000 Hz · 2 声道 · 16 bit -> 48000 Hz · 2 声道 · Float32 (浮点调音 · 浮点输出) pos=2004 index=0 underruns=0
rate96000mode7= dj BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 96000 Hz · 2 声道 · 24 bit -> 48000 Hz · 2 声道 · Float32 (浮点调音 · 混音前重采样 48 kHz) pos=2006 index=0 underruns=0
rate192000mode8= male BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 192000 Hz · 2 声道 · 24 bit -> 48000 Hz · 2 声道 · Float32 (浮点调音 · 混音前重采样 48 kHz) pos=2002 index=0 underruns=0
rate44100mode9= female BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 44100 Hz · 1 声道 · 24 bit -> 44100 Hz · 1 声道 · Float32 (浮点调音 · 浮点输出) pos=2002 index=0 underruns=0
rate48000mode10= folk BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 48000 Hz · 2 声道 · 16 bit -> 48000 Hz · 2 声道 · Float32 (浮点调音 · 浮点输出) pos=2010 index=0 underruns=0
rate96000mode11= instrument BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 96000 Hz · 2 声道 · 24 bit -> 48000 Hz · 2 声道 · Float32 (浮点调音 · 混音前重采样 48 kHz) pos=2006 index=0 underruns=0
rate96000mode12=  BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 96000 Hz · 2 声道 · 24 bit -> 96000 Hz · 2 声道 · Float32 (原音 · 浮点输出) pos=2005 index=0 underruns=0
rate96000mode13= pop BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 96000 Hz · 2 声道 · 24 bit -> 48000 Hz · 2 声道 · Float32 (浮点调音 · 混音前重采样 48 kHz) pos=2003 index=0 underruns=0
rate96000mode14= dj BLUETOOTH 蓝牙 · HK Aura Studio 4 AURA4 44100 Hz · 1 声道 · 24 bit -> 44100 Hz · 1 声道 · Float32 (浮点调音 · 浮点输出) pos=505 index=7 underruns=0
```
