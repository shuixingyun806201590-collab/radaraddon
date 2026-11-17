# SFX-HIT-1 真游戏探针（容器内）

用途：在真 Forge 47.2.0 + Create 0.5.1.j + CBC 5.8.2 里记录 CBC 命中结果（PENETRATE/STOP/BOUNCE、入水跳弹）、CBC 自带命中声与飞越声、客户端飞越几何，作为 [SFX-HIT-1](../../../../docs/ai/tasks/2026-11-17-sfx-hit1-impact-audio.md) 挂钩方案的取证。不含 radaraddon 生产代码。

文件都带 `.txt` 后缀，用时去后缀：`Probe*.java` 放 `src/sfxprobe/`（mixin 放 `src/sfxprobe/mixin/`），`mods.toml` → `res/META-INF/`，`sfxprobe.mixins.json` → `res/`，清单 `MixinConfigs: sfxprobe.mixins.json`。

环境按 [TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md) 搭（Forge 安装器、`fetch.py`、`mkmap.py`、ART 反向改名出 `mc-forge-official.jar`）；另需：
- 下载 `versions/1.20.1/1.20.1.json`（piston-meta 清单）再跑 `fetch.py`；
- 编译类路径加 `fmlcore/javafmllanguage/lowcodelanguage/mclanguage` 四个 jar；
- 模组：`create-1.20.1-0.5.1.j.jar`、`createbigcannons-5.8.2-mc.1.20.1-forge.jar`（Modrinth）。

运行：`launch.py` 输出里加 `-Dsfx.probe=true`（`Boolean.getBoolean` 只认 `true`；可选 `-Dsfx.mute=true` 静音 CBC 命中声），存档用服务端生成的超平坦世界；`ALSOFT_DRIVERS=null` 让 OpenAL 用空设备，`PlaySoundEvent` 才会触发。约 4 分钟自动退出，结果在启动目录 `sfxprobe.log`。
