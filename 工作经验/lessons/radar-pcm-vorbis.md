# 客户端 PCM 与 Vorbis 解码回归
2026-12-29，1.20.1 Forge 47.2.0，Windows，LWJGL 3.3.1，源码 7f27b93468ee。

- 症状为独立 JVM 遍历混合采样率、单声道与双声道 OGG 时提前退出。使用 stb_vorbis_get_samples_short_interleaved 强制输出 1 通道的方案两次未完成，其中一次捕获退出码 -1073740940。未定位到具体原生指令，不把它归因于某个单独的文件。
- 有效修复路径见 audio/OggPcmDecoder。用原通道数，每次最多 4096 帧 float，Java 做声道平均和 44100 Hz 重采样。打开的 Vorbis 句柄、输入内存与块缓冲均在 finally 释放。独立运行和 Gradle 中遍历全部 454 个有效 OGG 和 7 个 WAV 均完成。
- 另有 6 个零字节文件，git ls-tree 与文件长度确认。这是独立的无数据问题，解码前拦截。RadarSoundCatalog 先读资源包，失败时用卡中对应的包内录音。重载用新目录和代际，防止后台旧结果进入新世界。
- 拦截 AbstractSoundInstance 时原版 resolve 尚未绑定 sound，getVolume/getPitch 直接读取该字段会出错。用 Forge AT 读取原始参数，变体倍率只应用一次。
- 回归运行任务卡 2026-12-29-radar-audio 的 Gradle 命令，核对 RadarAudioOutputTest、RadarPcmMixerTest 和退出码。未启动游戏或声卡。
