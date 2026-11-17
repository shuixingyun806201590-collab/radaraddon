# GRP-1 A3：钩锁绳在真 Valkyrien Skies 里两船对拉（容器内回归）

`tools/ai/test_grapple.py` 只跑离线模拟。这里的材料把**绳的真源码**放进真 Forge 47.2.0 + VS 2.3.0-beta.10 里，用木板船在平海上对拉。搭环境照 [TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md) 和 [AIRC realvs](../../airc/realvs/README.md)。

**B 期起**：`grapple/*.java` 依赖 CBC，本目录的 `build.sh` 单独编不过了，A3 改用 [`../realgame/`](../realgame/README.md) 的 jar，只加 `-Dgrp.vs=true` 跑。本目录的驱动已是合并后的版本：
- 进世界 15 秒（`START = 300`）才造船，VS 要等地形和水；
- 船没浮在水面时判为 INVALID，不计入结果；
- P1 俯拍录帧；
- 用粒子画绳。

文件都带 `.txt` 后缀：它们要 Minecraft / VS 才能编译，加后缀是为了不被仓库里别的脚本当源码扫到。用时去掉后缀、按包名放好。

| 文件 | 放到 | 作用 |
|---|---|---|
| `RadarAddonMod.java.txt` | `com/yourname/radaraddon/` | 主类替身（绳的类靠注解自注册） |
| `VsPhysics.java.txt`、`VS2ReflectionHelper.java.txt` | `com/yourname/radaraddon/vs2/` | 绳用到的门面方法，签名同真门面，直接调 VS API |
| `GrappleVsTest.java.txt`、`GrappleVsPush.java.txt`、`GrappleVsClient.java.txt` | `com/yourname/radaraddon/selftest/` | 驱动的服务端、推力 inducer、客户端（截图、退出） |
| `build.sh.txt` | 工作目录下 `grp/` | 编译 → 打包 → ForgeAutoRenamingTool 改 SRG 名 |
| `mods.toml.txt` | jar 的 `META-INF/` | 测试模组壳 |
| `server.properties.txt` | 专用服务端目录 | 只用来**生成**平海存档（水 40 层） |

与真门面的差别：
- 替身里 `wake` = "不是 static"，没有 QoS 冻结和静态锁；
- 删船钩子由驱动在删船前手动触发。

## 运行
1. 生成存档：用专用服务端和 `server.properties.txt` 跑一次，`stop` 后把 `grpsea` 拷到客户端游戏目录的 `saves/`，删掉 `playerdata`。
2. 客户端游戏目录的 `mods/` 放 VS、KFF 和 `grp.jar`。启动脚本照 TK-017 的 `launch.py` 生成，JVM 参数加 `-Dgrp.vs=true`（注意：`Boolean.getBoolean` 只认 `true`），并加 `--quickPlaySingleplayer grpsea`。
3. 每次跑前整份重拷存档，删 `session.lock`。运行命令：`LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe xvfb-run -a -s "-screen 0 1280x720x24" bash launch-grp.sh`。
4. 结果：
   - 游戏目录 `grp-vs.log` 的 `SUMMARY` 和 `PASS` / `FAIL` 行；
   - `screenshots/grp-a3-*.png`；
   - 逐 tick 的绳日志在 `run.out` 的 `[RadarGrappleLog]` 行。

## 场景（判据见任务卡 §4 A3）
P1 到 P7 同时跑：
- P1：重船（炮端）对轻船（钩端），从约 45 格收到 6 格，保持 30 秒；
- P2：同 P1，钩点偏心 3 格、高 2 格；
- P3：轻船横向推到 15 格/秒后挂绳；
- P4：挂绳 3 秒后删掉轻船；
- P5：拴到 548 格外的地面点，再推过 550；
- P6：收到 6 格后用 3 倍 Tcap 推开 20 格，再松手；
- P7：单船拉到约 2 格/秒后松手，量水阻时间常数。

## 坑
- **专用服务端没有玩家时，VS 不模拟任何船**：`shipLoadDistance` = 128，玩家 128 格外的船位置冻结，但 `applyForces` 照样被调用，回报里张力是满的、距离不变。必须用客户端（或有玩家在场），并把所有船放在玩家 128 格内。驱动让旁观者跟着 P1 悬停。
- 船坞坐标的质心用 `centerOfMassInShip`（替身里同真门面加 0.5）。
