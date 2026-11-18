# SFX-HIT-1 真游戏探针（容器内）

用途：在真 Forge 47.2.0 + Create 0.5.1.j + CBC 5.8.2 里记录 CBC 命中结果（PENETRATE/STOP/BOUNCE、入水跳弹）、CBC 自带命中声与飞越声、客户端飞越几何，作为 [SFX-HIT-1](../../../../docs/ai/tasks/2026-11-17-sfx-hit1-impact-audio.md) 挂钩方案的取证。不含 radaraddon 生产代码。

文件都带 `.txt` 后缀，用时去后缀：`Probe*.java` 放 `src/sfxprobe/`（mixin 放 `src/sfxprobe/mixin/`），`mods.toml` → `res/META-INF/`，`sfxprobe.mixins.json` → `res/`，清单 `MixinConfigs: sfxprobe.mixins.json`。

环境按 [TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md) 搭（Forge 安装器、`fetch.py`、`mkmap.py`、ART 反向改名出 `mc-forge-official.jar`）；另需：
- 下载 `versions/1.20.1/1.20.1.json`（piston-meta 清单）再跑 `fetch.py`；
- 编译类路径加 `fmlcore/javafmllanguage/lowcodelanguage/mclanguage` 四个 jar；
- 模组：`create-1.20.1-0.5.1.j.jar`、`createbigcannons-5.8.2-mc.1.20.1-forge.jar`（Modrinth）。

运行：`launch.py` 输出里加 `-Dsfx.probe=true`（`Boolean.getBoolean` 只认 `true`；可选 `-Dsfx.mute=true` 静音 CBC 命中声），存档用服务端生成的超平坦世界；`ALSOFT_DRIVERS=null` 让 OpenAL 用空设备，`PlaySoundEvent` 才会触发。约 4 分钟自动退出，结果在启动目录 `sfxprobe.log`。

## 生产代码实跑（`hitsfx/`，11-17）

测试模组 = **真** `sfx/hit/*`、`client/HitSfxClient|HitSfxFlybyClient|HitSfxClientConfig`、5 个 `mixin/cbc/*HitSfx*|*SfxMute|*HitEffectContext`、`network/SafeClientDispatch`，加 `hitsfx/` 里的替身（主类只注册音效/通道/客户端配置；`VS2ReflectionHelper`、`BlastWorldPoint`、`TrackArmor`、`WheelArmor`、`OwnShipCbcBridge` 无 VS 版本）和驱动 `HitSfxTestDriver`（`-Dsfx.test=true`，可选 `-Dsfx.only=E` 只打水面道）。资源 = `sounds.json` 里 `hit_*`/`flyby_*` 条目 + `sounds/hit/*.ogg`。`mods.toml` 版本号必须是数字（`sfxhit-test` 会被 Forge 拒）。
运行加 `-Dradaraddon.hitsfx.log=true`，结果用 `hitsfx/analyze.py <run.out>` 汇总；关开关的对照在 `game/config/radaraddon-hitsfx-client.toml` 设 `enabled = false`。

## 录像（带声音，11-18）
`hitsfx/HitSfxVideoDriver.java.txt`（替换驱动，`-Dsfx.video=true`：白天、镜头固定朝靶场、各道间隔 6 秒、换道前 0.5 秒清掉上一道还在跳的弹、每发记毫秒 `MARK`）+ `hitsfx/record_video.sh.txt`：Xvfb `:77` + `ffmpeg x11grab -copyts`（视频时间戳是墙钟）录屏；声音用 OpenAL Soft 自带的 wave 输出（`ALSOFT_DRIVERS=wave` + `ALSOFT_CONF` 指定 `[wave] file=`），实时写游戏混音 WAV；按“WAV 出现时刻 − 视频首帧墙钟”对齐，按 `MARK` 生成字幕。剪辑命令要用输入端 `-ss`（输出端 `-ss` 会让字幕时间对不上）。

## 视觉（VFX-HIT-1，11-18）
- 同步：`hitsfx/sync.sh.txt <仓库> <sfxmod 目录>` 把真代码（`sfx/hit/*`、`client/HitSfx*|HitVfx*`、`client/particle/Hit*`、`vs2/ShipAnchorCodec|ShipAnchorPoint|ShipPointTransform`、5 个 mixin）和替身（主类注册粒子与粒子 provider、`ModParticles` 只有两个新 ID 且用匿名子类绕开容器里没有的 Forge 访问转换器、`ShipAnchor` 无 VS；`ShaderPipelineCompat` 用真类，没装 Oculus 时就是无光影，`SFX_FAKEPACK=1` 时换成替身、配 `-Dsfx.fakepack=true` 假装开着 BSL）拷进测试模组，再用 `hitsfx/build.sh.txt` 编译和改名。
- 录像：`record_video.sh` 的启动参数再加 `-Dsfx.vfx=true`，每道提前 1.5 秒切到约 9 格外的近景机位（`VFX_CAM` 表），I 道仍用原机位。日志 `-Dradaraddon.hitsfx.log=true` 每个事件出一行 `[HITSFX] vfx <kind> <material> <calibre> dist=… total=…`。
- 全量编译检查：只看改动行和新文件上的报错；`ModParticles` 的 `SimpleParticleType(boolean) has protected access` 是容器缺 Forge 访问转换器，原有 22 条注册同样报，不算问题。
- 光影（VFX-HIT-2，11-18）：Oculus 1.8.0 + Embeddium 0.3.31 + BSL v8.4 在容器的 llvmpipe（GL 4.5）上能进世界。三个文件从 Modrinth 下到单独目录、核对 sha512，只在这一轮放进 `mods/`、`shaderpacks/`，写 `config/oculus.properties`（`enableShaders=true`、`shaderPack=BSL_v8.4.zip`），跑完删掉。光影下首次建地形很慢，启动参数加 `-Dsfx.lead=400`（驱动整体推迟 20 秒），否则 A 道还在“Loading terrain”。
