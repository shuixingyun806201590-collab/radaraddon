# 海猴独立客户端音频
构建负责人 Codex · D:/CodexBuilds/radar-audio-1229 · feature/radar-audio-1229 · 源码提交 7f27b93468ee · 基线 integrate-optics-20261228@ef3ad1616
## 1 范围
audio、客户端音效、客户端 Mixin、资源、Gradle/JUnit。无服务端协议改动。
## 2 入口
先做独立 PCM、弹着和哨音，再在 AFTER_ENTITIES 采样动态声源，最后连接 SoundEngine 的 radaraddon 入口及客户端开关。
## 3 失败路径
非法值丢弃，过载优先保留告警，重载与离开世界隔离过期解码，设备失败有界退避。纯逻辑轻测，不覆盖运行包。
## 4 自检
300+32 声部、实时预算、限幅、非有限值、同速 120 m/s、飞掠钳制、暂停/退出/重载、实际资源、compileJava 和 JUnit。

## 5 已提交实现
- feature/radar-audio-1229@7f27b93468ee 已推 GitHub 并登记共享清单，已提醒负责打包的海猴会话。与 integrate-flow-1228@cf3d25992 的 git merge-tree 无文本冲突。未合并，未改装机 jar。构建前清单 230 项中本隔离基线缺 46 项，勿直接覆盖。
- HitSfxClient、RackFlightSound 与哨音门面直接提交。其他 radaraddon 实例经客户端 Mixin 进入统一控制器。保留原有 tick 的停止、TTL、油门和淡入淡出，LOWEST AFTER_ENTITIES 读取同帧相机与位置。NukeAudio、RegionalRainSound、NukeSirenSound 使用该入口，无需改原调度类。
- 44100 Hz，16 位双声道，256 帧，128 声部。解码队列普通 1024 和告警 128，待播 512，延迟 512。短音缓存 32 MiB，stream 另限 12 MiB，按整段解码，单段上限 120 秒。退出、换世界和重载更新代际并丢弃旧解码，暂停保留游标。
- 仅 namespace 为 radaraddon 的顶层事件进入独立链路。背震以 backface_rumble 别名读取原版爆炸样本，其他直接原版与 CBC 事件不改。目录原有的 6 个空 OGG 解析失败时使用以下包内事件，资源包提供有效文件时以资源包为准。

| 空样本 | 替代事件 |
|---|---|
| auto_cannon_fire | new_autocannon_fire |
| cannon_fire | naval_cannon_fire |
| emp_pulse | stalker.alert_pulse |
| missile_launch | missilelaunch |
| missile_explode | new_rocket_explode |
| shell_explode | new_mortar_explode2 |

## 6 验证证据
- Windows，Gradle 8.1.1，JDK 17 工具链。命令 `./gradlew.bat "-Dorg.gradle.jvmargs=-Xmx2400m -XX:ActiveProcessorCount=4" --offline compileJava test --tests "com.yourname.radaraddon.audio.*"`。成功，9 项全部通过，报告 `build/reports/tests/test/index.html`，日志 `build/audio-checks/final.log`。初始 768 MiB 构建堆耗尽，仅命令行调整。离线缺少 srgutils 0.4.11，仅在 testRuntimeClasspath 排除。未引入额外原生库。
- 300 单次与 32 循环后 96+32，告警抢占且受保护。预热 160 块，满载 500 块平均 0.104 ms，P99 0.203 ms，最大 0.219 ms，预算约 5.805 ms。覆盖软限幅、立体声、循环边界、声部抢占、滑音、无效值、同速 120 m/s 与飞掠 0.65–1.45、延迟和录音续播。
- 454 个有效 OGG 和 7 个 WAV 全量解码，6 个空 OGG 走回退。权重、别名、LRU、模拟设备暂停和清空、解码跨代拒收通过。未用真实声卡，上述耗时只统计混音。
- 旧 test_bomb_whistle_pcm.py、test_sonic_boom.py 通过。test_hit_sfx.py 逻辑 188/188，脚本总结果失败，因静态断言锁定主 377 和扩展 13，基线已是 388 和 16。两协议源码及旧断言均未动。
- 最后将 sounds.json 的新增键移至 shell_explode 前，规避整合线首行冲突，已比对 JSON 对象一致。
## 7 回退与文件清单
客户端 `config/radaraddon-hitsfx-client.toml` 的 `[audio]` 下 `independentAudio = false`，默认真。重启后对照。配置声明在 HitSfxClientConfig。未启动 Minecraft，Mixin 注入、F3+T、换维度、实船声像及听感需实机确认。

功能提交的 33 个文件如下。

- `build.gradle`
- `src/main/java/com/yourname/radaraddon/audio/FrameSound.java`
- `src/main/java/com/yourname/radaraddon/audio/IndependentAudioOutput.java`
- `src/main/java/com/yourname/radaraddon/audio/OggPcmDecoder.java`
- `src/main/java/com/yourname/radaraddon/audio/RadarAudioClient.java`
- `src/main/java/com/yourname/radaraddon/audio/RadarAudioResources.java`
- `src/main/java/com/yourname/radaraddon/audio/RadarPcmMixer.java`
- `src/main/java/com/yourname/radaraddon/audio/RadarSoundCatalog.java`
- `src/main/java/com/yourname/radaraddon/beampd/client/BeamPdBeams.java`
- `src/main/java/com/yourname/radaraddon/beampd/client/BeamPdSound.java`
- `src/main/java/com/yourname/radaraddon/cannon/giant/client/GiantFireSound.java`
- `src/main/java/com/yourname/radaraddon/cannon/giant/client/GiantSpinSound.java`
- `src/main/java/com/yourname/radaraddon/cannon/lance/client/LanceClientBeams.java`
- `src/main/java/com/yourname/radaraddon/cannon/lance/client/LanceLoopSound.java`
- `src/main/java/com/yourname/radaraddon/client/BombWhistleOutput.java`
- `src/main/java/com/yourname/radaraddon/client/FlightSoundPlayback.java`
- `src/main/java/com/yourname/radaraddon/client/HeliRotorLoopSound.java`
- `src/main/java/com/yourname/radaraddon/client/HitSfxClient.java`
- `src/main/java/com/yourname/radaraddon/client/HitSfxClientConfig.java`
- `src/main/java/com/yourname/radaraddon/client/RackFlightSound.java`
- `src/main/java/com/yourname/radaraddon/client/TrackDriveFx.java`
- `src/main/java/com/yourname/radaraddon/client/TrackDriveState.java`
- `src/main/java/com/yourname/radaraddon/client/TrackLoopSound.java`
- `src/main/java/com/yourname/radaraddon/client/fx/BackfaceRumbleSound.java`
- `src/main/java/com/yourname/radaraddon/limb/BionicWind.java`
- `src/main/java/com/yourname/radaraddon/linecharge/client/LineChargeRocketSound.java`
- `src/main/java/com/yourname/radaraddon/mixin/client/MixinRadarAudio.java`
- `src/main/resources/META-INF/accesstransformer.cfg`
- `src/main/resources/assets/radaraddon/sounds.json`
- `src/main/resources/mixins.radaraddon.json`
- `src/test/java/com/yourname/radaraddon/audio/RadarAudioOutputTest.java`
- `src/test/java/com/yourname/radaraddon/audio/RadarPcmMixerTest.java`
- `tools/ai/test_bomb_whistle_pcm.py`

另有本卡、AGENTS_HANDOFF.md、工作经验/INDEX.md、工作经验/lessons/radar-pcm-vorbis.md 四份协作文档。
## 8 独立复核
待复核。未由实现者签署独立验收。
