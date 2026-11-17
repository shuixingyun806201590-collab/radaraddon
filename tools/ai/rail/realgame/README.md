# RAIL：在真 Forge + Create + VS 客户端里跑滑轨（容器内回归）

`tools/ai/test_cvbg_rail1.py`、`test_cvbg_rail2.py` 只测纯类、桩世界和生成物。这里把**滑轨与转换的真源码**（`transition/**`、`client/RailCarriageRenderer`、`crane/rig` 的几何与驱动读取、`LoadedBlocks`、`ShipYardCaptureGuard`、`VS2ShipOps`、`CreateKineticRedeploy` 等）加几个替身编成一个小测试模组，装进真 Forge 1.20.1-47.2.0 + Create 0.5.1.j + Valkyrien Skies 2.3.0-beta.10 的客户端（集成服务端）里跑。方法见 [TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md)，搭建步骤同 [AIRC](../../airc/realvs/README.md) / [LIMB](../../limb/realgame/README.md)。

## 文件（`.txt` 后缀：要 Minecraft 才能编，不能被别的脚本当源码扫）

| 文件 | 作用 |
|---|---|
| `build_railmod.py.txt` | 收真源码 + `stubs/**`，按官方名 javac → 打包（滑轨方块状态、模型、OBJ 楔、纹理、语言、掉落表）→ ForgeAutoRenamingTool 改 SRG。环境变量 `RG`（工作目录）、`CP`（官方名类路径，每行一个 jar 或冒号分隔；ForgeGradle 缓存里的 forge / create / flywheel / registrate / VS） |
| `run.sh.txt` | 一轮：重拷存档、写 `options.txt`、自起 `Xvfb :99` 并用 `ffmpeg -f x11grab` 录屏到 `$RG/raw.mp4`、软件 GL 跑客户端、打印判定 |
| `mods.toml.txt` | 测试模组清单（依赖 create、valkyrienskies） |
| `stubs/RadarAddonMod.java.txt` | 主类替身：照真主类注册 `slide_rail`、`slide_rail_drive`（含物品）、`rail_carriage` 实体；构造时注册结构类型 |
| `stubs/vs2/VsPhysics.java.txt`、`VS2ReflectionHelper.java.txt` | 只含滑轨、转换与真 `VS2ShipOps` 用到的方法，直接调 VS 2.3 API（真类经反射到同一批对象） |
| `stubs/**` 其余 | 战役基地 / 工业维 / 蓝图伙伴 / TAOV / 保险 / 船坞存档等"拒绝条件"一律"不涉及"；`ShipYardSavedData` 只在内存里 |
| `stubs/selftest/RailClientSetup.java.txt` | 照真 `ClientSetup` 注册 `RailCarriageRenderer` |
| `stubs/selftest/RailGameTest.java.txt` | 驱动（`-Drail.test=1`），见下 |

## 一次性准备（工作目录 `$RG`，约 10 分钟）
1. 照 AIRC README "从零搭建" 1–3、8 步：Forge 安装器装 `$RG/server`、`$RG/client`；`client/versions/1.20.1/1.20.1.json` 从 piston-meta 取后跑 `fetch.py`；`launch.py` 打印启动命令存成 `$RG/launch.sh`，把 `-Dairc.client=1` 换 `-Drail.test=1`、`--gameDir` 指 `$RG/game`、`--quickPlaySingleplayer` 改 `rail`、`java` 换 JDK 17。
2. 存档：服务端 `server.properties` 设 `level-type=minecraft\:flat` **并写 `generator-settings`**（只写 level-type 会报 `No key layers`），`eula=true`，跑一次 `stop` 生成 `world`。
3. `python mkmap.py <client mappings.txt> <mcp_config mappings-merged.txt> $RG/official2srg.tsrg`（`mkmap.py` 在 AIRC 目录）。
4. `$RG/game/mods/`：Modrinth 的 `create-1.20.1-0.5.1.j.jar`、`valkyrienskies-120-2.3.0-beta.10.jar`、`kotlinforforge-4.11.0-all.jar`。

## 跑
```
RG=... CP=<classpath.txt> python3 tools/ai/rail/realgame/build_railmod.py.txt
RG=... bash tools/ai/rail/realgame/run.sh.txt        # RAIL_TIMEOUT 改超时（秒，默认 600）
```
一轮约 2 分钟（进世界约 30 秒，场景约 85 秒）。结果：`$RG/game/rail-test.log`、`$RG/game/screenshots/`、录屏 `$RG/raw.mp4`；日志里 `CAPTION|<毫秒时间>|<字>` 行与 `$RG/rec_start` 对齐即可剪辑加字幕。

## 驱动做什么、判据（11-17 一轮：20 项通过、0 失败、GL 错误 0）
- R：四条台阶（每 1 / 2 / 4 / 8 格升一格，地面三格宽）逐 tick 铺一格滑轨（`setBlock` 走真 `onPlace` → `RampShaper`）→ 每格 `SLOPE` = 整线 `RampShape`；拆 1:4 坡中一格 → 两段各自成形，补回 → 整线恢复；1:2 坡上换驱动座 → 取楔；单独一级台阶的端头楔加挡车器 → 楔不变。
- C：8 格长 VS 船（龙骨 8 根滑轨、8×3 甲板、舱、57 个物品的箱子）`createNewShipWithBlocks` → 选中船上滑轨 → `ShipToCarriage.install` → 驱动座下的创造马达 0 RPM 刹住、64 RPM 上 1:2 坡 → 岸端挡车器停住 → 反转开下坡、从敞开低端滑出 → 变回 VS 船。判据：安装 OK、只剩一份（VS 船消失）、到顶 v=0、每秒采样船身各格四点不在地形实心块里（结构自己骑的滑轨除外：楔格阶梯碰撞盒最多高出轨面 1/4）、俯仰到 0.4 以上（1:2 = 0.5）、变回后方块 37/37、物品 57/57。
- W：生存模式只按前进、不跳，走上 1:1 坡（终点 y = 坡顶轨面）。

## 坑
- 侧视机位别放进相邻台阶的石头里（会整屏黑）；本布局各线隔 12 格。
- Create 创造马达在软件渲染下是紫黑块：放到驱动座正下方（底面也是驱动座读轴的一面）。
- 采样"入地"时要跳过滑轨本身：楔格碰撞盒是 4 级阶梯，比轨面线高至多 1/4 格，船底贴轨面的点会落进去，不是穿模。
