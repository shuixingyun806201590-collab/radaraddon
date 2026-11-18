# GV-RG：容器里跑真游戏看 AI 坦克（TK-017 的地面 AI 用法）

卡：[GV-RG](../../../../docs/ai/tasks/2026-11-17-gvrg-real-game-tanks.md)。方法：[TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md)。

真 Forge 1.20.1-47.2.0 客户端 + 真 VS 2.3.0-beta.10 / Create 0.5.1.j / CBC + **整个 radaraddon（从分支源码编）** + TAOV 链（用户提供），
一个只依赖 Forge 的驱动模组 `gvreal` 按脚本摆人、刷坦克、摆相机、截图，逐秒记录；`judge.py` 按场景里事先写好的判据出 PASS / FAIL。

## 一次性搭建（约 10 分钟，1.5 GB）
```
RG=/home/user/rg bash tools/ai/ground/realgame/setup.sh          # Forge 客户端/服务端、原版库与资源、公开模组、编译类路径、SRG 映射、平地图
RG=/home/user/rg bash tools/ai/ground/realgame/build_driver.sh   # 驱动模组 → $RG/client/game/mods/gvreal.jar
```
有用户私有仓库的检出时加 `RG_LIBS=<检出目录>`：`pack-mods/*.jar`（TAOV 0.7.21、shaolib、cbcmoreshells、整合包的 CBC 等）放进客户端 `mods/`，替换公开版 CBC。
真模组 jar：`build_radaraddon.sh`（待用户的 `libs/` 到位后补）。

## 跑一轮（S0 约 70 秒）
```
RG=/home/user/rg bash tools/ai/ground/realgame/run.sh <存档目录或 .zip> tools/ai/ground/realgame/scenarios/s0_smoke.txt [超时秒]
```
结果在 `$RG/runs/<时间>-<场景>/`：`gvreal.log`（驱动逐秒行）、`latest.log`、`telemetry/`（radaraddon 的 `gv_tank` 遥测）、`screenshots/`、`judge.txt`。
JVM 开关：`GV_PROPS="-Dfoo=bar" run.sh …`。Java：`GV_JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java`（默认系统 java 21，同整合包）。

## 场景文件（`scenarios/*.txt`）
一行一步：`<秒> <动作> <参数>`，秒按游戏时间（服务端 tick / 20）从客户端进世界、画面稳定后算起；`#` 注释；`#! <判据>` 是判据（跑前写好）。
| 动作 | 参数 | 作用 |
|---|---|---|
| `cmd` | 命令 | 服务端命令（权限 4），输出进日志；要"玩家执行"的用 `execute as @p at @s run …` |
| `player` | `x y z yaw pitch [survival|creative|spectator]` | 摆玩家（AI 的目标；创造 / 旁观不会被打） |
| `spawn` | `<radar_gv3 spawn 参数> @ x y z yaw` | 地面点上放一个朝 yaw 的标记，由它执行 `/radar_gv3 spawn …`（车造在它前方 `SPAWN_AHEAD` 格），再删标记 |
| `cam` | `x y z yaw pitch` / `player` | 画面改从标记看（玩家留在原地当目标）/ 回到玩家眼睛 |
| `shot` | 名字 | 截图 `screenshots/名字.png` |
| `film` | `名字 间隔秒 张数` | 连拍（`名字-NNNN.png`，可用 ffmpeg 拼视频） |
| `mark` | 文字 | 日志打点 |
| `end` | | 存盘、退出（客户端自己走，不靠超时杀） |

判据（`judge.py` 顶部有全表）：`ready`、`status N`、`screenshots N`、`end`、`no_crash`、`mod ID`、`cmd_ok 文字`、`cmd_says 文字`、`ships N`、`moved 米`、`speed m/s`、`telemetry N`、`tanks N`、`fired N`、`hit N`、`mode 名字`。`python3 judge.py --selftest` 自测（含反例）。

## 离线城镇巡游（TK-020 的 12 个参考城）
`python tools/ai/test_ground_towns.py [--towns plain,hill] [--gate]`：每城 T-72 和轮式步战车各跑"进城到中心"与"穿城到最远街"两段（真履带 / 汽车台架 + GV-2 导航），出记分表；`--gate` 时不到达、放弃、替代终点、撞墙、翻车、下深水即失败。城用本树的规划器导出（v51 要 `feat/terrain-bench` 的规划）。

## 测试地图（给建城会话）
一张图 = **Forge 1.20.1 存档目录打成 zip**（含 `level.dat`、`region/`；原版方块即可，地形 / 城镇 / 公路照游戏生成或写入的样子）+ 同名 `.json`：
```json
{"name": "town-a", "desc": "小镇主街 + 十字路口 + 两条出城公路",
 "spawn": {"player": [x, y, z, yaw],
           "tanks": [{"team": "tac|red|blue", "kind": "t72|ifv", "at": [x, y, z, yaw]}],
           "goals": [[x, y, z]],
           "camera": [[x, y, z, yaw, pitch]]}}
```
坐标是地面站立格（脚下方块之上）。放用户私有依赖仓库的 `maps/`（存档体积大，不进主仓库）。我据此写 `scenarios/<图名>-*.txt` 与判据。

## 已验（容器，11-17）
- S0 冒烟：真 VS / Create / CBC 客户端进平地图、命令、摆人、相机标记、截图 5 张、自己存盘退出，判据 9/9；一轮 70 秒（软件渲染 20–50 帧）。

## 坑
- `cp.txt` 末行无换行：拼类路径要 `$(tr '\n' ':' < cp.txt):…`，否则最后一个 jar 和下一个粘在一起。
- ForgeGradle 6 + gradle 8.1.1 要 Java 17（`JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64`），Java 21 报 class file 65。
- 驱动编译要 KFF jar（VS API 的 Kotlin 标记接口）。
- Modrinth 上 VS 的 slug 是 `valkyrien-skies`；TAOV、shaolib 1.5+、cbcmoreshells 0.2+、ControlCraft 没有。
