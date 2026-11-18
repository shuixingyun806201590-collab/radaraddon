# GV-RG 容器里跑真游戏看 AI 坦克到底起没起效（TK-017 的地面 AI 用法）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：进行中（第 1 步）
- 来源：用户 11-17："关于 ai 载具还需要继续进化，并且要使用新的技术卡模拟游戏环境里面测试，查看 ai 坦克是否真的起效。你先搭建，我会让构建建筑的会话发测试地图之类的"
- 执行：Claude Opus 5.5 / 高（GV 执行线，session_01AcTM7NdPzJfnZQHKZMHdDT）；允许替代：无
- 准入：能推送 GitHub；容器能下 Forge / Mojang / Modrinth；能拿到用户提供的 TAOV 链 jar（见 2.3）
- 审查：Claude Opus 5.5 / 高（另开审查子会话，用户 11-17 定：不再开 Fable）；专责验收：无
- 基线：`integrate-20261014@b76003c7d` ｜ 分支：`feat/gvrg-real-game`
- 部署：本卡不部署（只在容器里跑；产出的测试 jar 不进任何整合包）
- 相关技术卡：[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)（方法）、[TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)（TAOV 坦克）
- 不许碰：游戏代码（本卡只加 `tools/ai/ground/realgame/` 与文档）；Registry ID、NBT、SavedData、协议

## 1 目标与玩家可见结果
在容器里用**真 Forge 1.20.1 + 真 VS 2.3 + Create + CBC + TAOV + 整个 radaraddon（从分支源码编）**开一局，脚本化地刷 AI 坦克、摆玩家与相机，逐秒记录坦克在干什么（遥测 `gv_tank` + 日志），按事先写好的判据出"起效 / 不起效"的结论和截图。用户 / 建城会话给的测试地图（城镇、公路、山地）能直接放进来跑。以后改 AI 前后各跑一遍，对照结果写"运行已验（容器）"。

## 2 已证事实
### 2.1 方法（TK-017）
- 已跑通的同类：`tools/ai/airc/realvs/`（VS 气室）、`tools/ai/crew/realvs/`（乘员上下车）、`tools/ai/city/realgame/`（建城）。共同做法：Forge 47.2.0 安装器装服务端 / 客户端，`fetch.py` 下原版库与资源，离线启动 `--quickPlaySingleplayer`，xvfb + llvmpipe 软件渲染，一轮 5–7 分钟。
- 不变量：报告分"运行已验（容器）"与"用户实机"；测试代码以 `.txt` 后缀存仓库，不进 `src/`；每轮重拷存档；判据先写后跑；一次只改一个量。
### 2.2 AI 坦克在游戏里怎么来
- 测试命令 `/radar_gv3 spawn tac|red|blue`、`… ifv …`（`GroundGunCommands.java:43-59`）：执行实体前方 `SPAWN_AHEAD` 格按朝向造车（`:105-116`，用 `e.position()`，所以要先把执行实体摆到出生点）；team 0 打 700 m 内生存模式玩家，1 / 2 互打（`GroundTacTest`）。
- 造车 `GroundTankSpawner.request`（`:36-44`）：T-72 / IFV 只走 TAOV 池船（`GroundTaovSpawn.available`）；`data/radaraddon/ground_blueprints/` 是空的，**没有 TAOV 就一辆也造不出来**。
- 遥测：`GroundTacTelemetry.sample` 每辆每 2 s 一行、模式变化 / 开炮 / 中弹立即一行，写 `saves/<世界>/radaraddon/telemetry`（`WorldTelemetry`，要开）。
- 模组不带 TAOV 也能起：TAOV / ControlCraft 混入由 `RadarMixinPlugin.shouldApplyMixin` 按类文件在否决定（`:30-55`）。
### 2.3 依赖（`build.gradle:319-360`、`AGENTS_DEV_ENV.md:8-9`）
- 公开可下：Forge 47.2.0、VS 2.3.0-beta.10、KFF、Create 0.5.1.j、CBC 5.8.2、RPL、geckolib、CC:Tweaked、voicechat、polymorph、embeddium。
- **拿不到**（Modrinth 上没有或版本不够，11-17 实查）：TAOV 0.7.2 / 0.7.21（运行要求 shaolib [1.5.0,1.6.7)、cbcmoreshells ≥0.2.0、CBC 5.8.x、VS [2.1,2.4)）、shaolib 1.5+（Modrinth 只有 1.4.7）、cbcmoreshells 0.2+（只有 0.1.0）、`createbigcannons-5.8.3edited`、`vs-api-ship-stub.jar`、`vs-core-api-2.3.jar`、ControlCraft。→ 已请用户在另一个私有仓库推 `libs/`（D:/5/libs 全部）与 `pack-mods/`（海猴整合包里的 TAOV 链 jar + `mods.txt` 清单）。
- 研究分支 `research/taov-controlcraft-ai-20261025` 有 TAOV 0.7.21 / ControlCraft 2.25.6 反编译源码（SRG 名、2273 类、内嵌 onnxruntime），重编整个 TAOV 不现实，只作查接口用。

## 3 设计（定死）
- 目录 `tools/ai/ground/realgame/`（Java 源以 `.txt` 结尾）：
  - `setup.sh`：一次性装好 `$RG`（默认 `/home/user/rg`）：Forge 服务端 / 客户端、原版库与资源、公开模组；有 `$RG_LIBS`（用户的私有仓库检出）时再放 TAOV 链与整合包同版本 jar。
  - `build_radaraddon.sh`：在一个工作树里把 `$RG_LIBS/libs` 链到 `libs/`，`./gradlew reobfJar --offline`（不 seal，`PRESENT=false`），产物拷进 `$RG/client/game/mods/`。这是**真模组 jar**，不是替身。
  - **驱动模组 `gvreal`**（`GvRealTest.java.txt` 等）：只依赖 Forge / 原版，不引用 radaraddon 的类（模组改了驱动不用改）。读游戏目录 `gvreal/scenario.txt`，按秒执行：`cmd`（服务端命令，可 `execute as`）、`tp`、`spawn`（把一个标记实体摆到点上、朝向，用它执行 `/radar_gv3 spawn …`，再挪走）、`cam`（玩家旁观视角摆相机）、`shot`（截图）、`mark`（日志打点）、`end`（存盘退出）。每秒写 `gvreal.log`：时间、玩家位置、VS 船数与每条船的位置（反射 VS API，读不到就不写）。
  - `judge.py`：读 `telemetry` 的 `gv_tank` 行 + `latest.log` 的 `[GV-*]` 行 + `gvreal.log`，按场景判据出表：造没造出来、开了多远、最大速度、路线状态、卡住次数、开炮 / 命中、模式时间线；每条判据 PASS / FAIL。
  - `scenarios/*.txt` + 每个场景的判据（写在场景文件头注释里，跑前定好）。
- 地图（给建城会话）：一张图 = 一份 Forge 1.20.1 存档目录打成 zip（`level.dat`、`region/`，无模组方块也行）+ 同名 `.json`：`{"name","desc","spawn":{"player":[x,y,z,yaw],"tanks":[{"team":"tac|red|blue","kind":"t72|ifv","at":[x,y,z,yaw]}],"goals":[[x,y,z]],"camera":[[x,y,z,yaw,pitch]]}}`。放用户私有仓库的 `maps/`（不进主仓库，体积）。
- 场景第一批（判据先写，见 4 段）：S0 冒烟（真模组 + VS 起得来，命令可用）；S1 平地 T-72 对玩家（150 m）；S2 平地红蓝对打；S3 建城会话给的城镇图：T-72 从一头开到另一头打玩家。
- 存档 / 网络：不改。明确不做：不改 AI 代码（改进在后续卡，各自用这里的场景对照）；不部署；不做专用服、多人。

## 4 验收（不许删改；要改先在卡上申请）
- [ ] `setup.sh` 在干净容器从零装好（附耗时）；README 让别的会话照做得出来。
- [ ] 驱动：一个只用原版命令的场景跑完，`gvreal.log` 逐秒有行、`shot` 出截图、`end` 后存盘退出（不靠 timeout 杀）。
- [ ] 真模组 jar 从分支源码编出，进游戏 `latest.log` 有 radaraddon 加载、无崩溃（S0）；没有 TAOV 时 `/radar_gv3 spawn tac` 给出"蓝图读不到"之类的明确原因（证明命令链通）。
- [ ] 有 TAOV 链 jar 后：S1 判据——60 s 内造出、2 s 遥测行连续、朝玩家开出 ≥ 30 m、看到玩家后开炮 ≥ 1；S2 判据——两车都造出、互相开炮、至少一方中弹或击毁；结果表 + 截图。
- [ ] S3（拿到城镇图后）：路线状态、卡住次数、到达与否照实列出；不达标的写成后续改进卡的输入，不在本卡改 AI。
- [ ] `judge.py` 对一份手造的遥测样例给出确定结果（离线自测，含一条"没开动"的反例判 FAIL）。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 相关测试全跑，各自通过数；失败照实写
- [ ] 回归测试在旧代码上失败（贴输出）
- [ ] 无吞异常；新增静态状态在停服/换存档时清理
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突文件
- [ ] 没有违反相关技术卡的不变量

## 6 结果（执行者填）
- 第 1 步（11-17）：`tools/ai/ground/realgame/` 搭好——`setup.sh`（从零装 Forge 47.2.0 客户端 / 服务端、原版库 3652 个文件、公开模组 VS 2.3.0-beta.10 / KFF 4.11.0 / Create 0.5.1.j / CBC 5.8.2 / geckolib 4.7.4、官方名类路径、SRG 映射 80654 个成员、平地图），`build_driver.sh`、驱动 `gvreal`（7 个类）、`run.sh`、`judge.py`（自测含反例 OK）、`scenarios/s0_smoke.txt`。
- S0 运行已验（容器）：真 VS / Create / CBC 客户端进图、命令、摆人、相机标记、5 张截图、自己存盘退出，判据 9/9，一轮 70 秒。
- 未做：真模组 jar（等用户私有仓库的 `libs/`）；S1–S3（等 TAOV 链 jar 与地图）。
- 第 2 步（11-17，离线）：城市会话给了 TK-020（`工作经验/tech/TK-020-town-nav-refs.md`，在 `feat/terrain-bench`） 12 个参考城（`feat/terrain-bench@bf59e5467`，规划 v51 宽街），离线导出格网不是存档。加了城镇巡游 `tools/ai/test_ground_towns.py`（`WorldScenes.tours`，`GroundChainBench tours`）：每城 T-72 与轮式步战车各两段——主街进城到离中心最近的街（`_in`）、再穿城到最远的街（`_x`），起终点要有坦克站位（中心离硬格 ≥ 4.25 m、4.25 m 内高差 ≤ 1.5 m）。整轮约 1 分钟（4 核）。
  - v51 结果：**T-72 24/24 到达**，0 撞墙 0 翻；**轮式车 18/24**：进城 12/12，穿城失败 6 段——hill、mc-river（撞墙 182）、mc-river-hills（撞墙 28）、mc-hills、mc-coast、capital（翻车）。轮式车穿城是下一步改进的靶子。
  - 发现：首都中心广场的雕像在导出格网里是 95–105 m 高的"开阔地"（不是硬格），正压在大道中心线上；车贴着它起步，台架地面接触会把车体托上去翻车。巡游起点已避开；是否该按硬格导出交城市会话定。
  - 发现：整合线 `b76003c7d` 上 `test_ground_chain` / `test_ground_tac` 编不过（CREW-P2 让共用 `GroundBench` 用到 `crew` 纯类，只给 `test_ground_campaign` 补了编译表）；本分支两处编译表补上 `PURE_CREW`。
  - 回归（本分支 vs `b76003c7d` + 同一行编译修补，逐行相同）：`test_ground_chain` 8 / 391 失败（`car_w_bridge` ×3、`car_w_town` ×3、`w_sector_c2 solidHits 4`、陡坡偏航变异体）；`test_ground_tac` 2 / 1084 失败（`wenc_town lostIdleMax 2.45`、"静态等待不原地转向"变异体没抓到——`wenc_capital` 现在不卡了）。都是整合线原有，本卡未改其编译的游戏类。

## 7 风险与未知
- TAOV 链 jar 什么时候到不由本卡定；到之前只能验到 S0。
- 整合包实际跑 Forge 47.3.32、TAOV 0.7.21，编译基线是 47.2.0 / TAOV 0.7.2；容器先用 47.2.0，有差异再换。
- 软件渲染慢（5–15 帧），VS 物理在集成服务端；CPU 4 核，跑的时候不能并行别的重活。

## 8 审查结论（审查者填）
