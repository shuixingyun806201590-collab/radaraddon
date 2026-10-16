# 05 设计一型敌人的工作流（每次都这样做）

## 0 开工前
- 任务卡第 2 段先抄本书 00 的真相表相关行；技术卡索引搜 `AI 联合作战`、`TK-001`。
- 在独立 worktree 做（同 EW-02 做法：`git worktree add D:/5-<卡号> <基线>`，联接 `libs` 与 `tools/seal`），不碰共享 `D:/5`。

## 1 定角色（10 分钟）
一句话："玩家会看到 ___"，从第 4 章挑一个套路，写清今天做近似版还是等原语。写进卡第 1 段。

## 2 蓝图：机体与挂架事实
**飞机必须有**：TAOV `ai_flight`（接管要写它）、`ai_air`（判飞机）、脑方块 `radaraddon:bvr_air_brain`（或幽灵路线所需的我方装备之一）、真实挂架（第 1 章 §2 的 kind）。
**驱逐舰必须有**：TAOV `ai_helm` + `naval_navigator` + `ai_manager`；我方搜索雷达 + 跟踪雷达（半主动弹靠它）；装填好的挂架或军火核心；想躲反辐射弹要是 TAOV AI 船（W5）。
**水雷/鱼雷/反辐射/反舰**：挂了也只会走泛用路径（第 1 章 §2），写卡时明说。
蓝图文件 = TAOV 存出来的 `<ns>-<name>.nbt`（gzip NBT，根含 `schematicsKey/schematicsContent`）。

## 3 程序：三份文本
1. **V1 工坊程序**（飞机，今天生效）：按第 3 章 §1 写节点；角色判定靠节点（AGM/BVR/FOX2/直升机/轰炸）；CFG_SPEED/YAW/WEPKIND/POLICY 必填。编辑在游戏内控制台；随 jar 蓝图的 NBT 目前**没有** `prog`，所以要么蓝图名字匹配默认程序（il28/noxes-fox2/noxes-bvr/rseji），要么在实例里编辑后重新存蓝图并验证 `prog` 保留（第 7 章未证项）。
2. **船策略**（驱逐舰）：难度 1–5 预设 + 允许的武器；没有 `pol` 就是难度 1。
3. **积木 B1**（规格）：放 `examples/<型号>.blk`，跑 `python tools/ai/test_ds_blocks.py` 式离线验证；J0 后直接用。

## 4 蓝图入 jar（整合线上的 `docs/ai/JAR-AI-BLUEPRINTS.md` 原文更细）
```
python tools/ai/jar_ai_blueprint.py add "<路径>/default-foo.nbt" --type aircraft|ship --strength 80 --weight 0 [--namespace radaraddon --name foo --replace]
python tools/ai/jar_ai_blueprint.py check     # 必须 PASS
python tools/ai/test_jar_ai_blueprint.py      # 必须 PASS
```
提交 `.nbt`、`index.txt`、`ai_vehicles/bundled.json` 三样；`--weight 0` 不自然刷新。构建日志要有 `jar AI 蓝图 N 份`。磁盘同键蓝图优先，测试实例要先移走同键文件。生成：`/cai join <ns> <name>` 再 `/cai spawn <ns> <name> ~ ~20 ~40`（TAOV 0.7.21 要坐标），返回 1 不等于生成成功，要看船与 AI 网络。

## 5 基准场景
复制 `src/main/resources/radaraddon/bench/s1_2v2_fighter.properties` 为 `<场景>.properties`。它的全文（`unset` 处填单位）：
```
id=s1_2v2_fighter
version=1
dimension=radaraddon:arena_sea
rounds=10
seedBase=1
settleTicks=200
fightTicks=36000
spawnPerTick=2
jitterPos=40
jitterHeadingDeg=5
blue.iff=1
blue.origin=0,200,-1000
blue.headingDeg=0
blue.spacing=80,0,0
blue.units=unset
blue.stayStatic=false
red.iff=2
red.origin=0,200,1000
red.headingDeg=180
red.spacing=80,0,0
red.units=unset
red.stayStatic=false
```
规则：
- `blue.units=ns:name*N;…` 或 `red.ships=key*N`；`stayStatic`、`requirePiloted`（飞机默认 true）、`requireRadiating`。
- 场景在 jar 内，**改了要重新构建**。
- 命令（权限 2）：`/radar_bench units`（列飞机）、`ships`（列原理图键）、`run <id> [轮] [种子]`、`status`、`stop`、`probe`。操作者要在场景中点 512 格内。
- 中止原因：`ABORT_SPAWN / ABORT_NOT_PILOTED / ABORT_NO_RADAR / TIMEOUT`。

## 6 跑数与读数
- 改前（基线）与改后各 ≥10 轮，同场景同种子。
- 主 CSV 看 `blueKills redKills blueLosses redLosses blueDmgMass msptP95`；`-w3.csv` 看 `shotsAgmGate shotsLittleBombGate targetRadiatingSamples targetSilentWindows targetLostTick firstHitTick`。
- 文件在 `<世界>/radaraddon/bench/<id>-<时间>.csv` 与 `_SUMMARY.txt`。
- 自己加的临时 trace 交付前删掉；看 `[ai-rwr]`（`/radar_diag airwr on`）、`[radar-evade]`、`[AamSeeker] LOST`。

## 7 交付（卡第 5/6 段）
- [ ] 挂架表（kind、数量）；不依赖虚拟弹
- [ ] V1 程序 SNBT / 船策略 / `.blk` 全文入库（`examples/` 或卡附录）
- [ ] 蓝图 `.nbt` + `index.txt` + `bundled.json` 提交号；`check`、`test_jar_ai_blueprint.py` 输出
- [ ] 场景文件；改前改后 CSV 路径与关键列；`msptP95` 差值
- [ ] "玩家会看到"的每一句各一条证据
- [ ] `tools/ai/check_ai_sense_guard.py` 通过；没有读全知表
- [ ] 报告区分：编译通过 / 运行已验 / 运行待验

## 8 迭代节奏（和用户对着数字调）
每轮只改 1–3 处（一个旋钮、一个条件、一个挂架），跑 10 轮，记一行"改了什么 → 哪列变了多少"。不记数字的改动视为没做。
