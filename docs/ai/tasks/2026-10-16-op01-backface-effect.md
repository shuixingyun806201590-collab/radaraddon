# OP-01 方块层背面效果（Minecraft 模组玩法机制）

> 给执行者：这张卡就是你的提示词。第 3 段设计已定（用户 2026-10-16 拍板），照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 报告与事实不符、删验收、没推送说推送，扣分比返工重。效果演示页：https://claude.ai/artifact/PXCqiwy6ZXH1eaVkxSukRx（私有，用户可截图转交）。
> 本卡是 Minecraft 1.20.1 Forge 模组的游戏玩法：体素方块破坏任务的一个附加阶段、一组粒子特效和一个网络包。所有数值都是游戏平衡用的抽象值。

- 状态：`114d4bb` **compileJava 通过**（2026-10-16 Grok，47s）；合后桩测 PASS 3235 + 协议 7；测试包 `ca26eac` 仅 EW-TEST-FX01，**未部署三包**。Grok 4.6 再合 `test-ship-20261016@d8f57ce3` **编译通过**；游戏项⑤ / S3 **未运行**（用户 10-16 取消船上实测）。Astra 入射轴/命中面阻塞见第 8 段，叠 [FX-02](2026-10-16-fx02-impact-snapshot.md)
- 来源：用户 2026-10-16 提出新玩法，Opus 出设计与演示页，用户确认：受影响对象 = LivingEntity（含玩家）+ 低韧性方块；触发门槛 power ≥ 13；同船实体照常计算
- 执行：Claude Opus 5.5 / 最高（全部代码，含特效与效果——用户 2026-10-16 指定由 Opus 操刀 + 纯函数/任务级测试）；编译与游戏实测：Grok 4.6 / xhigh；允许替代：无
- 准入：执行者能推送 GitHub；编译者能在 D:/5 `compileJava --offline` 并进复制实例
- 审卡：Claude Fable 5.1 / 最高（写卡人是 Opus，必须给 Fable 审卡）；代码审查：Claude Fable 5.1 / 最高（A 档：`destruction` 包 + 新网络包）；专责验收：GPT 6 Astra（用户 10-16 指定；范围限 munition 通道协议 7 与弹体入射方向/命中点，结论写第 8 段）
- 基线：`fix-blast-20261015@141a29b`（FX-01 A 支最终版；未合整合线前在其上叠）｜分支名：`op01-backface`。FX-01 A 合入整合线后改为合到整合线上
- 部署：本卡不部署；审查通过且 FX-01 已合后合整合线，随下一次部署
- 相关技术卡：[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（世界坐标中心点、整格计剂量、船域等待上限、每次事件一行日志——全部保留）
- 不许碰：FX-01 已定数值（剂量系数 48、衰减、单射线上限、核心半径/核心剂量/按层厚扣减、贯通预算、每拍 45 ms 预算）；`AiCombatMass`（见第 3 段 G）；已有注册 ID；主通道 `RadarAddonNetwork` 的消息编号与协议号

## 1 目标与玩家可见结果
带实体来源、power ≥ 13 的破坏事件，命中一叠方块层却**没有贯通**时，在这叠方块的背面产生一个区域效果：背面亮起、喷出一束粒子、一个半透明扩散环在舱内扩到半径 R；R 内与背面空气连通的 LivingEntity 受到一次伤害数值并获得反胃效果、轻微击退，低韧性方块（玻璃、羊毛、灯、木板）受到剂量而碎；R 外与隔墙的不受影响。贯通时不出现，由已有的爆炸射线从洞里继续（FX-01 已做）。
日志：该事件的 `[weapon-destruction]` 行多出 `bf=R/k`（未触发 `bf=-`）。
设计意图（厚层不透）：入射轴上走满 `MAX_STACK=8` 格仍在实心里就不触发，所以很厚的叠层（例如 9 层以上的铁）背面没有效果；层数不够厚时被核心阶段整叠打通，也不触发（见第 2 段层数表）。实测"厚层没反应 / 薄层没反应"都不是缺陷。

## 2 已证事实（基线 `fix-blast-20261015@141a29b`）
- 任务顺序：`DestructionJob.step` = 殉爆准备 → 船域解析 → secondary → 射线前的**核心阶段** `core()`（`corePending`）与**贯通阶段** `bore()`（`jetPending`）→ 射线 → 提交阶段。核心/贯通只在 `ray<rays` 分支之后运行，所以 contact 任务与被拒任务天然跳过。
- 核心阶段：`DestructionMath.coreRadius(p)=clamp(1.5+0.2p,2,6)`；`armourInFront` 沿入射方向往回量 Σ10T×路径；`coreLayerDose`：外露面必到破坏线，更深格 `coreDose−前方层`。被打通的格 `bored=true`。
- 入射方向：`WeaponDestruction.submitChecked` 对所有有实体来源的事件，用来源实体的世界速度填 `request.direction()`；船域里用 `frame.vector(dir)` 转船体系。
- 格快照 `DestructionCell`：`toughness`（CBC 韧性）、`hardness`、`fluid`、`shape`、`bored`；`service.sample` 返回 null = 区块未就绪，必须 `waits++` 并下一步重试。
- `AiCombatMass.onBurst` 已在各爆炸过程里记账，本卡不追加。
- 网络：`munition/runtime/net/MunitionNetwork`（通道 `radaraddon:munition`，协议 `"6"`，消息从 0 编号）。主通道不加消息。
- 已有爆炸视觉 `WariumBlastFx`（主通道 `WariumBlastFxPacket`）不改。
- 已有实体爆炸伤害 `WeaponEntityBlast.apply` 用 `getSeenPercent`，被墙挡住的实体本来不吃伤害；本卡补的正是"墙后、与背面空气连通"的这部分，不重复。
- 伤害归属：`WeaponDestructionService.attackerOf`（来源实体爆炸后已移除时取 owner）。
- **层数表**（核心阶段公式，T=9 铁层，入射轴上；中心在被击面外 0.25 格）：

  | power | 核心半径 r | 核心打通层数 | 触发至少要几层 | 恰好该层数时 remT / k / R |
  |---|---|---|---|---|
  | 13 | 4.1 | 2 | 3 | 9 / 0.65 / 2.55 |
  | 15 | 4.5 | 2 | 3 | 9 / 0.70 / 3.15 |
  | 18 | 5.1 | 3 | 4 | 9 / 0.75 / 4.05 |
  | 22 | 5.9 | 3 | 4 | 9 / 0.80 / 4.77 |
  | 24–30 | 6 | 4 | 5 | 9 / 0.81–0.85 / 4.88–5.10 |
  | 36–40 | 6 | 5 | 6 | 9 / 0.88–0.89 / 5.25–5.32 |

  例：power 13 打 4 层 → 前 2 层打通，remT=18，k=0.31，R=1.2。

## 3 设计（定死）
**A. 纯函数 `destruction.BackfaceMath`（顶层类，无 MC 依赖）**
- `MIN_POWER=13`；`SOFT_TOUGHNESS=3`（玻璃、羊毛、灯、木板、按钮与多数小部件；铁 9、石 6 不算）；`MAX_STACK=8`。
- `k(remT,p)=max(0.3, 1−remT/(2p))`，`remT` = 入射轴上未打通方块层的 Σ韧性×路径。
- `radius(p,k)=min(6,0.3p)·k`。
- `entityAmount(p,d,R,k)=(4+0.8p)·(1−d/R)·k`，`d>R` 为 0。
- `softDose(d,R,k)=40·k·(1−d/R)`（足以破坏韧性 ≤3 的格：破坏线 10T ≤ 30），`d>R` 为 0。
- `particles(p)=min(120,40+4p)`。

**B. 触发与背面点（`DestructionJob`，核心与贯通之后、射线之前，新阶段 `bfPending`）**
- 条件：`request.source()!=null`、`power≥13`、`request.direction()` 非零。
- **域的选取**：把世界中心经各船域 `frame` 转成域内坐标，取 `bounds` 含它的第一个船域；都不含则用地形域。
- **走格**：用 DDA（同 `armourInFront` 的写法），`L` 为该格内路径长，最多 `MAX_STACK` 格，逐格 `service.sample`（null→`waits++` 下一步重试）。第一格是含中心的空气格（中心在被击面外 0.25），按"前面还没有实心"继续走：
  - 实心且未打通（`!bored`）：`remT += T×L`；
  - 实心且 `bored`：继续，不计 `remT`；
  - **液体格**：视为挡住，本次不触发（不计入 `remT`）；
  - 不可破坏格：本次不触发；
  - 前面已有至少一格实心后遇到的第一个空气格：其中心为背面点 `B`，停止；
  - 走过的实心格全部 `bored`（= 贯通）或走满 `MAX_STACK` 仍在实心里：不触发。
- 触发时任务记 `bfCenter`（域内坐标）、`bfShip`、`bfR`、`bfK`；存档键 `bf`/`bfX/Y/Z`/`bfShip`/`bfR`/`bfK`/`bfDone`。`R<0.5` 不触发。

**C. 低韧性方块（同一阶段，逐格推进、可续跑）**
- 从 `B` 在同域做**空气连通**广度遍历（6 邻接），只走空气格，半径 ≤R。
- **续跑机制**（Fable 复看后作者定稿）：只持久化 `bfSoft`（已加过剂量的低韧性格，按 `airSections` 的分段位集方式存读档）；**不存队列，也不存已访问空气格**。每次运行（含读档后）都从 B 重新跑 BFS，访问判定用**本次运行的临时集合** `bfAir`（不持久化，遍历完成后留在内存里给 D 段查脚下格）。低韧性格只在**首次进入 `bfSoft`** 时加剂量，所以中断与否结果一致。遍历完成置 `bfDone=true`（持久化）。
- 每个被访问空气格的 6 邻居若实心、`toughness≤SOFT_TOUGHNESS`、可破坏、非液体、不在 `bfSoft` 里：`cell.dose += softDose(d,R,k)`（d = 格中心到 B），加入 `bfSoft`；不标 `bored`，交给原提交流程（保护过滤、掉落规则照旧）。T>3 的格不加。
- 遍历上限 4096 格，按**本次运行**访问数计（不含读档前已访问的）。

**D. LivingEntity（服务端，`BackfaceEffect.applyEntities`）**
- **时机**：C 段遍历完成（`bfDone` 由 false 变 true）的那一步**立即**施加，并同时发 E 段特效包；不等整个任务（射线阶段还要几十拍，实体会走开，玩家也看不出因果）。读档后 `bfDone` 已为 true 的任务不再重复施加。
- B 转世界坐标，取周围 R 的 AABB 内 `LivingEntity`（含玩家）；只算脚下格在 `bfAir` 连通集里的（隔墙不算）。
- 数值 `entityAmount`；`DamageSource` = `level.damageSources().explosion(attacker, attacker)`，`attacker` 取现有 `WeaponDestructionService.attackerOf`（来源实体已移除时取 owner）。水平击退 0.4×入射方向；`MobEffects.CONFUSION` 时长 `60+40·(1−d/R)` tick。
- 创造 / 旁观模式玩家：跳过数值、击退与反胃（`hurt` 会拒数值，但手动加的击退与效果不会，必须显式跳过）。
- 同船实体照常计算，与 `WeaponEntityBlast` 一致（它也不分队伍）；不另加保护区或队伍判断。每实体每事件一次。

**E. 客户端特效**
- 载荷抽成纯 record `destruction.BackfaceFxPayload`（维度 id 字符串、船 id、B、方向、R、power、种子），带 `write(ByteBuffer)` / `static read(ByteBuffer)`；新 S2C 包 `munition/runtime/net/BackfaceFxPacket` 只包一层，转 `FriendlyByteBuf`。
- `MunitionNetwork` 协议 `"6"→"7"`；在 `register()` 里加**消息号 1**（现有只有 0），方向 S2C，同 `MunitionBatchPacket`。发给 B 周围 96 格内玩家。
- 客户端 `client/fx/BackfaceFx`（顶层类），全部在船体坐标里放（每帧用船当前变换转世界）：
  1. 背面亮面：发光方片 `backface_glow`，+1–4 tick 淡出；
  2. 粒子锥：新注册粒子类型 `radaraddon:backface_chip`（provider + 2×2 贴图），数量 `particles(p)`×品质系数，半角 35°，速度 7–19 格/秒，有重力，碰方块即停并冒一缕烟，颜色随寿命橙黄→橙→灰；
  3. 扩散环：`backface_ring`，在 `RenderLevelStageEvent` 里用**自有 buffer** 画，+1–10 tick 扩到 R 后淡出；原版 `POOF`×12；
  4. 烟尘：`CAMPFIRE_COSY_SMOKE`×10 慢速 + `WHITE_ASH`；火星：`SMALL_FLAME`×6 落在粒子停住处；
  5. R 内本地玩家：低音调提示音（原版 `ENTITY_GENERIC_EXPLODE` 降调、淡入淡出）+ 0.3 秒轻微镜头抖动。
- 粒子数量按原版粒子设置 `mc.options.particles()`：ALL / DECREASED / MINIMAL 分别 ×1 / ×0.5 / ×0.2；MINIMAL 只放 1 和 3。（`OptClientSettings.Quality` 是光学画面分辨率档，不用于此。）

**F. 日志**：`DestructionTrace` 行追加 `bf=R/k`；7 条结论分类不动。

**G. 明确不做**：不追加 `AiCombatMass` 记账（已由爆炸过程记过，再加会重复）；不改核心/贯通/标定；无实体来源（殉爆、接触）不触发；空中事件（无方块层）不触发；不跨船（只在 B 所在域）。

## 4 验收（不许删改；要改先在卡上申请）
`tools/ai/test_weapon_destruction.py` 增加以下断言（调用真实 `BackfaceMath` 与 `DestructionJob`，桩世界）。**交付时演示：去掉"已打通则不触发"后第 3 条失败；把连通遍历改成球内全算后第 6 条失败。**
1. 纯函数：`k(0,13)=1`、`k(18,18)=0.5`、`k(1000,18)=0.3`；`radius(18,0.5)=2.7`、`radius(30,1)=6`；`entityAmount(18,0,4,0.75)=13.8`、`d>R` 为 0；`softDose(0,R,1)=40`；`particles(13)=92`、`particles(30)=120`。
2. 门槛（桩里直接标 `bored`，不依赖核心数值）：power 12 未贯通 → 不触发；power 13 未贯通 → 触发（`bfR>0`）。
3. 贯通不触发（桩里把入射轴上实心格全部标 `bored`）：无 `bf`、无低韧性方块剂量、无实体数值；同时液体格挡在轴上 → 不触发。
4. 背面点（核心联动核对）：4 层 T=9、power 18、方向 +x，走真实核心阶段 → 前 3 层打通，B 在第 4 层后第一格空气，`remT=9`，`k=0.75`，`R=4.05±0.01`。
5. 无来源 / 无方向 / contact 任务 / 不可破坏格在前 → 不触发。
6. 隔墙：B 与一低韧性方块之间有一道完整 T=9 墙 → 该方块剂量为 0；同距离无墙的低韧性方块剂量 >0。
7. 只作用低韧性方块：R 内 T=9 的格剂量不变；T≤3 的格按 `softDose` 增加。
8. 存档：触发后在遍历中途存读档（`bfAir/bfSoft` 已部分填充），读档后重跑 BFS，所有低韧性格的最终剂量与不中断一致、没有格加两次（同现有 mid-ray restart 写法）。
9. `BackfaceFxPayload` 对 `ByteBuffer` 往返一致（纯 record，不需要 MC 桩）；读源码常量断言 `MunitionNetwork` 协议串为 `"7"`、`BackfaceFxPacket` 注册为消息 1（同 R3 的做法）。
- 编译：Grok 4.6 本机 `compileJava --offline` 输出贴第 5 段；合入前 `reobfJar --offline`（含 sealCores）。
- 游戏内（复制实例，不碰三包；弹种威力与层数按第 2 段层数表配）：①power 12 的弹种（如空对地导弹 AGM-1）打 4 层铁 → 不触发；②power 18 的弹种（航空炸弹）打 4 层铁舱壁，舱内放村民、玻璃、羊毛、木板、铁块 → 背面亮面、粒子锥、扩散环可见，R 内村民受数值并反胃、被推开，低韧性方块碎，铁块不动，R 外不受影响；③同一弹种打 3 层铁 → 被核心整叠打通、不触发；④隔一道墙的村民不受影响；⑤船航行中命中，特效贴着船；⑥日志该行有 `bf=R/k`；⑦单发与 4 发连发各记一次帧时间，无明显卡顿。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`op01-backface@114d4bb`（含 FX-01 A `9532c5e`）
- [x] 编译通过：`D:/5-op01` detach `114d4bb` `./gradlew compileJava --offline --rerun-tasks`（干净，无编译修复）。同 worktree 另验用户指定 `20954b2`：`compileJava --offline --no-daemon`（见下）
- [x] `test_weapon_destruction.py` 合后树全过：`PASS 3235` ＋ `PASS munition network contract: protocol 7, message 1 = BackfaceFxPacket`；`test_destruction_drops.py` `PASS 6`
- [x] 新注册的粒子类型、贴图、协议号写进第 6 段

`D:/5-op01@114d4bb` `compileJava --offline --rerun-tasks` 末行：

```
    private static void initServerLevelAccess(ClassLoader cl) {
                        ^
注: 某些输入文件使用或覆盖了已过时的 API。
注: 有关详细信息, 请使用 -Xlint:deprecation 重新编译。
注: 某些输入文件使用了未经检查或不安全的操作。
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告

BUILD SUCCESSFUL in 47s
1 actionable task: 1 executed
```

用户指定代码 `20954b2`（本会话，`D:/5` 工作区脏故用 worktree；`GRADLE_USER_HOME=C:\Users\3k9s\.gradle`，`JAVA_TOOL_OPTIONS=-Xmx1024m`）：

```
cd D:\5-op01
git checkout --detach 20954b2960428542785602c0213fdb8435bc28ab
.\gradlew.bat compileJava --offline --no-daemon
```

```
77 个警告

BUILD SUCCESSFUL in 51s
1 actionable task: 1 executed
```

同提交先前 `reobfJar --offline --no-daemon`（含 sealCores）`BUILD SUCCESSFUL in 1m 2s`；产物 `D:/5-op01/build/libs/early-warning-1.0.0.jar` 58517248 字节 SHA256 `8CE4D5C037A51A753E98A8A8C401274D88ADC74C0801E8E8647B20ABE676ED32`；`radaraddon/build.properties` `commit=20954b296042` `dirty=false` `built=2026-10-16T01:16:00.398011Z`。

## 6 结果（执行者填）
**2026-10-16 Grok 4.6：编译通过；合后桩测 PASS 3235 + 协议 7；测试包 `ca26eac`（`cd17eec`+`114d4bb`）仅进 EW-TEST-FX01，munition=7；游戏项①–⑦ 引爆未运行。未部署三包，未推送 integrate。**

### 编译 / 测试包 / 桩测
- 编译：独立 worktree `D:/5-op01` detach `114d4bbf264f79fbd1336164ded2e95b4bc7e700`，未改源码。末行见第 5 段。
- 本地测试包：`D:/5-fx-test` 重置 `integrate-20261014@cd17eec` 后 merge `114d4bb` → `ca26eac9db02`（parents `cd17eec` `114d4bb`，不推送）。merge-tree 无冲突。`reobfJar --offline` 含 `sealCores`：`BUILD SUCCESSFUL in 3m 4s`。
- 产物：`early-warning-1.0.0.jar` 58533976 字节 SHA256 `9B1EC173DB4E090C2BE72B66845077F3C12371BB8B22951D90F484EAD69B610B`。`radaraddon/build.properties`：`version=1.0.0` `commit=ca26eac9db02` `dirty=false` `built=2026-10-16T01:29:48.816068Z`。源码 `MunitionNetwork VERSION="7"`。已覆盖 `EW-TEST-FX01`（`D:/5-tests/FX01-instance/mods/`）。三包未写。
- 合后树 `python tools/ai/test_weapon_destruction.py`：
```
PASS 3235 actual-job/math/codec assertions; cells=1653 upper/lower=1.0144364422268852 front/back=4.32446615564503
PASS munition network contract: protocol 7, message 1 = BackfaceFxPacket
```
- `python tools/ai/test_destruction_drops.py`：`PASS 6 destruction drops`

### 游戏内 ①–⑦（`EW-TEST-FX01`，`Early Warning 1.0.0 build=ca26eac9db02 dirty=false protocols main=356 eo=4 munition=7 …`）
铁墙/舱/村民已刷（`/fill` 1581+288+舱内玻璃羊毛木板铁+3 村民；截图 `screenshots/2026-10-16_09.48.57.png`）。`/summon radaraddon:agm_1tanshe` 与 `bombtanshe` 实体出现，但 `/radar_destruction status` 全程 `submitted=0 finished=0 applied=0`，无 `[weapon-destruction] blast` 行。命令召唤箭无 `shoot()` 速度；`BombtansheEntity.tick` 在 `inGround` 时直接 `discard` 不走 `onHitBlock`。需挂架发射后再验。
- ① power 12 AGM-1 打 4 层铁：未运行（已 summon，墙完好，无 bf 行。日志 `召唤了新的 entity.radaraddon.agm_1tanshe` + `WeaponFlight` hook）
- ② power 18 航弹打 4 层铁舱：未运行（舱内物已放，炸弹 summon 未引爆）
- ③ 同弹打 3 层铁：未运行（3 层墙已刷，未引爆）
- ④ 隔墙村民：未运行（隔墙+村民已刷，未引爆）
- ⑤ 船航行中命中：未运行（无航行船；审查必改项依赖实际命中）
- ⑥ 日志 `bf=R/k`：未运行（无 blast 行）
- ⑦ 帧时间：闲置空中 97 / 最低 86 / 平均 196（`2026-10-16_09.47.13.png`）；墙前 118 / 最低 107 / 平均 116（`2026-10-16_09.50.54.png`）。单发与 4 发连发、粒子「最少」各一发：未运行（未引爆）。`options.txt` `particles:0`（全部）未改。

### 本会话补记（Grok 4.6 / xhigh，用户指定 `op01-backface@20954b2`）
**编译通过；运行已验=身份/协议 7、隔离投放、竖直 50 格投弹能进 destruction 任务；运行待验=背面特效/⑥ `bf=`（世界破块无 blast 行）与④⑤。本卡不部署。**

- 工作区 `D:/5` 当时在 `cr-offline-20261014` 且有未提交改动，未切换检出；源码在 `D:/5-op01` detach `20954b2`。`compileJava --offline --no-daemon` 见第 5 段（51s）。
- 密封 jar 曾写入复制实例 `EW-TEST-FX01\mods\early-warning-1.0.0.jar`（SHA `8CE4D5C0…`，备份 `early-warning-1.0.0.jar.pre-op01-20261016-091740.bak`）。之后同目录被其他会话换成 `ca26eac`（SHA `9B1EC173…`，见上节）。**三包未写**：海猴 / `TAOV2 Sea Power` / `2.3c` 仍为 58504688 SHA `B1915CB34418726C`（`03d7cca` 部署物）。
- 因 `EW-TEST-FX01` 被 `GrokFxOp01`/`ca26eac` 占用，20954b2 改在隔离目录 `D:\5-tests\OP01-instance` 加载（C: 不整包复制）。身份：`Early Warning 1.0.0 build=20954b296042 dirty=false protocols main=356 eo=4 munition=7`。jar SHA256 `8CE4D5C037A51A753E98A8A8C401274D88ADC74C0801E8E8647B20ABE676ED32`。
- **第一次 EW-TEST（20954b2，世界「新的世界」）**：数据包 `op01:tick` 在玩家旁 `~18 ~3 ~` 给 `agm_1tanshe`/`bombtanshe` 写了 `Motion:[-2.5,0,0]`。`/radar_destruction status` 先 `submitted=0`，随后 **`submitted=4 finished=4 applied=4101 stale=4` `activeP95Us=17260 maxUs=37650 maxDelayTicks=25 serverAverageMSPT=70.74931`**。无 `[weapon-destruction] blast … bf=` 行——命中沙滩地形；`DestructionTrace` 对破块的地面爆破返回 null。截图 `versions/EW-TEST-FX01/screenshots/2026-10-16_09.34.54.png`（弹坑 + FPS 叠加 18/60）。此项**不能**当①–⑦ 通过。
- **隔离实例近距/SHIPIFIED（作废）**：`/function op01:compact4` 刷 4 层铁舱后 `SHIPIFIED!`；墙前水平召唤 `submitted=0`（`BreadMissileVsSafety`：无发射船且离出生点 <12 格则放过；导弹另要 `ARMING_TICKS=25`）。用户更正后本轮只做顶板正上方 50 格、不与方块重叠：`/execute positioned <x> ~50 <z> run summon … {Motion:[0.0d,-1.5d,0.0d]}`。侧面命中与船上命中（⑤）本轮未运行，等 TEST-01/02 自动发射工具。
- **竖直 50 格投弹（隔离 `op01world`，创造飞行/`/tp`，未走上垫）**：4 层铁 `248–252 / y80–83` + 橡木舱 `y76–79` 中心 `(250,77,250)`；3 层铁 `278–282 / y80–82` 中心 `(280,77,250)`。每发后 `/radar_destruction status`。隔离 `latest.log` 全文 **`bf=` 出现 0 次**。
  - ① AGM-1 p12 / 4 层：10:15:37 `250.5 133.5 250.5`；10:15:39 舱内村民爆炸死亡；`jobs=0 submitted=1 finished=1 applied=50 activeP95Us=15350 maxUs=15350 maxDelayTicks=6 serverAverageMSPT=8.491269`。村民仍死，**不能**当「p12 不触发背面」。**不通过**。
  - ② 航弹 p18 / 4 层：垫重置后 10:17:21 同坐标；10:17:22 村民爆炸死亡；`submitted=2 finished=2 applied=100 activeP95Us=15472 maxUs=15472 maxDelayTicks=6 MSPT=7.567743`；F2 `OP01-instance/screenshots/2026-10-16_10.17.29.png` 叠加 116|最低37|平均115。镜头在雨空，**未见**亮面/粒子锥/扩散环；本发舱内未放齐玻璃/羊毛/铁对照。**不通过**（特效未拍到）。
  - ③ 航弹 p18 / 3 层：10:18:10 `280.5 132.5 250.5`；10:18:11 两名村民爆炸死亡；`submitted=3 finished=3 applied=150 maxUs=15472 MSPT=6.654131`。贯通后洞内爆炸会伤村民，无 `bf=-` **不能**证「不触发」。**不通过**。
  - ④ 隔墙村民：本轮未运行（等 TEST-01/02）。
  - ⑤ 航行中贴船：本轮未运行（等 TEST-01/02）。
  - ⑥ 日志 `bf=R/k`：不通过。世界破块任务 `DestructionTrace` 返回 null，status 有 submitted 仍无 blast/`bf=` 行。
  - ⑦ 单发 / 4 发帧时间：单发 AGM `maxUs=15350`；单发航弹 `maxUs=15472`、叠加最低 37。紧贴 4 连发 10:19:12 互爆作废（`submitted=7 applied=150`，铁垫仍 100 格）。拉开四角后再投 10:22:27：`submitted=11 finished=11 applied=372 activeP95Us=15350 maxUs=15472 maxDelayTicks=9 MSPT=6.7273865`；F2 `OP01-instance/screenshots/2026-10-16_10.22.36.png` 可见四团爆炸，叠加 **117 | 最低 16 | 平均 116**。服务端 maxUs 未升高；客户端最低 16，**不能写无明显卡顿**。
- 下一步：TEST-01/02 挂架/自动发射打船，才能验 ④⑤ 与带 `bf=R/k` 的 blast 行；不要把世界破块 `submitted>0` 当背面通过证据。

### 本会话补记（Grok 4.6 / xhigh，`op01-backface@62981a6`；上一轮 `20954b2` **作废**）
**编译通过；运行已验=测试包身份 munition=7、地形命中打出 `backface`/`bf=` 行；运行待验=第 4 段数值（R/k/entities）与反胃对照。本卡不部署。不推送 integrate。**

- 测试包：`D:/5-op01` merge-tree `b581de5`×`62981a6` 无冲突；本地 `--no-ff` 合为 `0b3166b07a66`（parents `b581de5` `62981a6`，**不推送**）。`reobfJar --offline --no-daemon` `BUILD SUCCESSFUL in 1m 44s`，`sealCores` `sealed D:\5-op01\build\libs\early-warning-1.0.0.jar`。产物 58544582 字节 SHA256 `BEF20717DA36BB615BC89D91A8945AC2C761EF2218C961F257A3AD7FD2FEFE96`；`build.properties` `commit=0b3166b07a66 dirty=false built=2026-10-16T02:33:56.310002Z`。
- 实例：`D:\5-tests\OP01-instance`（世界 `op01world`，用户 `GrokOp01b`）。**未写** EW-TEST-FX01（仍 58533976 / `ca26eac`）与三包。身份：`Early Warning 1.0.0 build=0b3166b07a66 dirty=false protocols main=356 eo=4 munition=7 …`
- 场景：地形 4 层铁 `248–252/y80–83` + 石底橡木舱，舱内玻璃/羊毛/木板/铁 + 铁傀儡 `tag=op01in`；墙后铁傀儡 `tag=op01wall` 在 z=247；3 层铁 `278–282/y80–82`。竖直 50 格 `Motion:[0.0d,-1.5d,0.0d]`。创造玩家在舱内仰视。
- ① AGM-1 / 4 层 10:51:26：`submitted=1 finished=1 applied=51 maxUs=31379`。**无** `[weapon-destruction] blast` / `backface` 行（p12 非 candidate，地形破块仍静默，不是 `bf=-`）。`data get ActiveEffects` 无输出。截图 `screenshots/op01_62981a6_agm.png` 舱内天花板，叠加 44|最低18|平均15。与「无 backface、无反胃」方向一致，但缺指定的 `bf=-` 行。**不通过**。
- ② 航弹 / 4 层 10:51:39：**不是** `bf=-:nodir`。原文见下。`R=1.62 k=0.30 remT=96 entities=0 soft=0`（期望 R≈4.05 k≈0.75 entities≥1）。舱内铁傀儡无反胃日志；软块剂量 0。舱内截图 `screenshots/op01_62981a6_bomb4_ring.png` 可见一小团半透明穹顶，亮面/碎片锥看不清。**不通过**（日志有 backface，但数值/实体不对；R 过小到不盖 y=77 傀儡）。
- ③ 航弹 / 3 层 10:51:51：期望 `bf=-:through`、无 backface 行。实际仍触发 backface，`R=1.62 k=0.30 remT=64`。**不通过**。
- ④ 墙后铁傀儡：`backface entities=0`，无 ActiveEffects 行，未吃到反胃。不能当作「R 内有、墙后无」对照（舱内也是 0）。
- ⑤ 未运行：需要 TEST-01/02 发射工具。
- ⑥ ②③ 原文：
  - ② ` [weapon-destruction] backface 6e972581 at 250.5 79.5 250.5 ship=0 R=1.62 k=0.30 remT=96.0 air=14 soft=0 entities=0 `
  - ② ` [weapon-destruction] blast 6e972581 at 250.5 84.3 250.5 power=18.0 rays=1536 jet=0 ships=[] dropped=[] dosed=50 shipDosed=0 filtered=0 stale=25 broken=25 shipBroken=0 peak=603/T32.0 sub=0 bf=1.62/0.30 ticks=3 -> ok `
  - ③ ` [weapon-destruction] backface ed182bc4 at 280.5 79.5 250.5 ship=0 R=1.62 k=0.30 remT=64.0 air=14 soft=0 entities=0 `
  - ③ ` [weapon-destruction] blast ed182bc4 at 280.5 83.3 250.5 power=18.0 rays=1536 jet=0 ships=[] dropped=[] dosed=50 shipDosed=0 filtered=0 stale=25 broken=25 shipBroken=0 peak=611/T32.0 sub=0 bf=1.62/0.30 ticks=3 -> ok `
- ⑦ 单发 AGM `maxUs=31379`（31.4 ms），叠加 44|18|15；单发航弹同一 maxUs，叠加 110|20|52。4 连发 10:52:01 `submitted=7 applied=370 activeP95Us=26801 maxUs=31379 maxDelayTicks=13 MSPT=6.35`。客户端最低 18/20，**不能写无明显卡顿**。
- 观察：62981a6 的地形 `bf=`/`backface` 行已出现。R/k 卡在最小值（k=0.3）是因为 remT=96/64，核心未按层数表打通；竖直命中面/入射轴更像 Astra B2，**不是** `bf=-:nodir`（B1）。

### 护甲表核对 + T=9 重测（Grok 4.6 / xhigh，不改代码，仍 `0b3166b`）
**编译通过（沿用上一包）；运行已验=本包铁块被覆盖成 T=32、`end_stone_bricks` 运行时 T=9 且 ②③ 对上表；运行待验=竖直入射的水平击退位移（设计上为 0）、⑤。本卡不部署。不推送 integrate。**

1. **上一轮 ②③ 用的方块**：`minecraft:iron_block`（fill `248–252/y80–83` 与 `278–282/y80–82`）。
   - CBC 原版 jar `createbigcannons-5.8.3edited.jar` → `data/minecraft/block_armor/iron_block.json`：`{"toughness": 9, "hardness": 1}`。这是该 jar 里 **唯一** `toughness=9` 的条目（另有 `item_vault` 6.0）。
   - 本整合包 kubejs 覆盖 `D:\5-tests\OP01-instance\kubejs\data\minecraft\block_armor\iron_block.json`：`{"toughness": 32, "hardness": 2.0}`。同目录还有 `netherite_block` 32、`obsidian` 20；**没有任何 kubejs `block_armor` 文件写 9**。
   - 与日志吻合：② `remT=96.0` / blast `peak=…/T32.0` → 4×32；③ `remT=64.0` → 2×32。`k=max(0.3,1−96/36)=0.3`，`R=5.4×0.3=1.62`。
2. **无条目时的回落**：javap `BlockArmorPropertiesHandler$1.toughness` = `Block.m_7325_()`（`getExplosionResistance`）。本包 `kubejs/startup_scripts/natural_blast.js` 把 `minecraft:end_stone` 的爆炸抗性改成 **11**（先误用 end_stone：4 层 `remT=22`、3 层 `remT=11`、`peak=/T11.0`，不是 9）。
3. **本包运行时确为 T=9 的方块（核对后写明）**：`minecraft:end_stone_bricks`。无 CBC/kubejs `block_armor` 条目、不在 `natural_blast.js` 里；回落爆炸抗性 9。重测 blast `peak=/T9.0`，4 层与 3 层 remT 差 9。
4. **重做 ② 4 层 / ③ 3 层**（竖直 50 格 `Motion:[0.0d,-1.5d,0.0d]`，地形，铁傀儡 `Invulnerable`，创造在舱内；隔离 `op01world`）：
   - ② 11:10:28 `backface d3e9124c at 250.5 79.5 250.5 ship=0 R=4.05 k=0.75 remT=9.0 air=25 soft=27 entities=1`
   - ② 11:10:29 `blast d3e9124c at 250.5 84.3 250.5 power=18.0 … peak=775/T9.0 … bf=4.05/0.75 ticks=23 -> ok`
   - ③ 11:10:41 **无** `backface` 行；`blast 4284f955 at 280.5 83.3 250.5 power=18.0 … peak=759/T9.0 … bf=-:through ticks=18 -> ok`
   - 期望 ② `R=4.05 k=0.75 remT=9`、③ `bf=-:through`：**对上**。舱内截图 `screenshots/op01_t9_bomb4_fx.png` 有橙色碎片/亮斑；3 层 `op01_t9_bomb3_through.png` 顶板打穿。
5. **④ 傀儡放在实际 R 内再测反胃/击退**（R=4.05，B=`250.5 79.5 250.5`；舱内 `op01in` 约 1.2 格，墙后 `op01wall` 在 z=247.5、铁墙 z=248，几何距离也 <R）。同包复测 11:14:27：
   - `backface fc78abfb … R=4.05 k=0.75 remT=9.0 … entities=1`
   - `blast … bf=4.05/0.75`
   - 探针（blast 完成后）：`OP01 ALIVE in` / `ALIVE wall`；**`OP01 HASFX in`**（`ActiveEffects[0]` 有值；召唤时未给任何效果，来源只能是背面 `CONFUSION`）；**`OP01 NOFX wall`**。
   - 击退：代码是水平 `0.4×入射方向`。竖直投弹入射 ≈ `(0,-1,0)`，水平分量为 0，**看不到水平击退**是该几何下的设计结果，不是墙后漏打。`data get Motion` 在函数源下没有打进 `latest.log`，不写已观察到位移。
- ⑤ 仍未运行：需要 TEST-01/02 发射工具。
- 身份未变：`Early Warning 1.0.0 build=0b3166b07a66 dirty=false … munition=7`。未写 EW-TEST-FX01 与三包。

**2026-10-16 Opus 5.5：代码已推送 `op01-backface@20954b2`；编译通过=待 Grok；运行已验=无；运行待验=第 4 段游戏项①–⑦。**

- 新增：`destruction/BackfaceMath`、`BackfaceFxPayload`（纯 record）、`BackfaceEffect`（实体 + 发包）；`munition/runtime/net/BackfaceFxPacket`；客户端 `client/fx/BackfaceFx`（事件订阅）、`BackfaceBurst`（船体坐标帧）、`BackfaceRumbleSound`；`client/particle/BackfaceChipParticle`。
- **新注册 ID**：粒子类型 `radaraddon:backface_chip`（`ModParticles.BACKFACE_CHIP`，provider 在 `ClientSetup.onRegisterParticles`）；资源 `assets/radaraddon/particles/backface_chip.json`、`textures/particle/backface_chip.png`（2×2）。
- **协议**：`MunitionNetwork` `"6"→"7"`，消息 0 不变，**消息 1 = `BackfaceFxPacket`**（S2C，`PacketDistributor.NEAR` 96 格）；主通道未动。客户端经 `MunitionClientBridge.installBackface` 安装（`MunitionDisplaySetup`）。
- 改动：`DestructionJob` 新阶段 `backface()`（`!jetPending&&bfPending`，核心之后、射线之前）＋存读档键 `bf/bfFound/bfDone/bfShip/bfC{X,Y,Z}/bfR/bfK/bfRem/bfSoft`；`WeaponDestructionService` 在 `job.step` 后消费 `bfFire` → `BackfaceEffect.fire`，`attackerOf` 改包级并加按 request 的重载；`DestructionTrace` 加 `bf=R/k`（未触发 `bf=-`），7 条分类不动。
- 测试：`tools/ai/test_weapon_destruction.py` 桩服务加 `world` 显式体素（韧性/硬度/液体/预打通），验收 1–9 全部调用真实 `BackfaceMath`/`DestructionJob`；第 4 条走真实核心：B=(4.5,.5,.5)、remT=9、k=0.75、R=4.05；另核 3 层被核心整叠打通不触发。
- 反例演示（演示后已还原）：
  - 去掉 `if(!open)return 0;`（已打通则不触发）→ `AssertionError: op01-3 through: no backface, no soft dose, no entity part`
  - BFS 改为穿墙（实心格也入队 = 球内全算）→ `AssertionError: op01-6 glass behind a wall gets nothing 6.57572103578978`
- **与卡的偏差（请审查者裁）**：
  1. 域选取用 `bounds.inflate(1)` 包含中心（中心在被击面外 0.25 格，贴边船体的中心可能落在 bounds 外一点点），与 `core()` 的 `inflate(1)` 一致；
  2. D 段"脚下格"取脚底 +0.05 与 +0.6 两点，任一在 `bfAir` 即算（站在地毯/台阶上时脚底格是实心）；
  3. BFS 不采样 R 外的邻格（不为 R 外未加载区块等待）；液体格不通行；
  4. 船在客户端查不到时**不播放**（不做世界坐标退化，payload 只带船体坐标；发包范围 96 格内船必已加载），第 7 段风险 4 相应收窄；
  5. 扩散环画在 B 所在的**船体水平面**（舱内站立视角可见），隔墙靠深度测试遮挡，未按空气连通集裁剪；
  6. 粒子碎片自做碰撞（世界格 + 船体格），停住时冒 `SMOKE` 一缕，前 6 片（×品质）停处放 `SMALL_FLAME`；碎片每拍按船的位移平移，贴船走。
- **审查必改已修（2026-10-16，`op01-backface@6ed1819`）**：`BackfaceEffect` 船域改用船的**当前**变换——背面点 `VsPhysics.pointToWorld(ship,bfCenter,false)`，实体脚下格 `VsPhysics.pointToLocal(ship,pos,false)`；`VsPhysics.shipById` 查不到船或变换为空时退回快照 `frame`。发包与 payload 不变。测试 3233 仍全过（此处为 MC 类型，桩测不到，靠游戏项⑤验）。第 7 段风险 4 已按审查改写。
- **并入 FX-01 A 最新（2026-10-16）**：`op01-backface@114d4bb` = 合入 `fix-blast-20261015@9532c5e`（射流跳过核心已打通格）；`test_weapon_destruction.py` PASS 3235（3233 + A 支新增 2），`test_destruction_drops.py` PASS 6；对 `integrate-20261014@cd17eec` merge-tree 无冲突。**编译与实测以此提交为准。**
- **地形实测可观测（2026-10-16 Opus，`op01-backface@62981a6`）**：Grok 竖直投弹实测发现地形命中且有破块时 `DestructionTrace` 按设计不打行，游戏项⑥在地形上永远看不到 `bf=`。改：背面候选（有来源、power≥13）只要碰到方块层就必出一行，触发为 `bf=R/k`，未触发为 `bf=-:<原因>`（`through`/`thick`/`liquid`/`unbreakable`/`weak`/`nodir`；空爆 `nostack` 不强制出行）；另在效果触发那一拍打一行 `[weapon-destruction] backface <id> at x y z ship R k remT air soft entities`。原因存档键 `bfWhy`。与第 3 段 F 的偏差：`bf=-` 后加 `:原因`。`test_weapon_destruction.py` PASS 3246（+11）。**以后实测一律用此提交或更新的提交，`20954b2` 的结果不算数。**
- **改读 FX-02 的 `incident()`（2026-10-16 Opus，`op01-backface@0ab6611`）**：合入 `fx02-impact-snapshot@c607866`（冲突两处：存读档行、测试文件，已解）。背面候选、走格轴线、实体推力都改读 `request.incident()`，不再读 `direction()`（Astra OP01-B1）；无 `incident` 不触发，日志 `bf=-:noincident`（原因名 `nodir` 改为 `noincident`）。命中面/中心点（OP01-B2）随 FX-02 的入口改动一起生效。新增断言：有 `direction` 无 `incident` 不触发；`direction`=(0,0,1)、`incident`=(1,0,0) 时背面沿 x 找到 (4.5,.5,.5)。`test_weapon_destruction.py` PASS 3273；drops 6 / runtime 70 / registry 65 / farflight 17。对整合线 `b581de5` merge-tree 无冲突。合并顺序：FX-02 先合，本卡后合。
- **并入 FX-02 审查返修（2026-10-16，`op01-backface@becb149`）**：合入 `fx02-impact-snapshot@a9b8cec`，冲突两处（存读档行、服务 trace 行）已解；trace 行同时带 `bf=`、`inc=`、`snap=`。`test_weapon_destruction.py` PASS 3278。**编译与实测以此提交为准。**
- **并入 FX-02 Astra B2 返修（2026-10-16，`op01-backface@77b52d1`）**：合入 `fx02-impact-snapshot@f64df87`（冲突仅测试编译清单，取并集）；在最终合并树上 `test_weapon_destruction.py` PASS 3285 + 协议契约，farflight 22、drops 6。对整合线 `70621cc` 无冲突。**编译与实测以此提交为准。**
- 本机已跑：`test_munition_runtime` 70、`test_munition_registry` 65、`test_munition_farflight_runtime` 17 全过；`test_ship_damage` 文本契约过（其 Java 段要 Windows JDK，本机跑不了）。

### 本会话补记（Grok 4.6 / xhigh，`op01-backface@becb149` 含 FX-02 `a9b8cec`；上一份 `c607866`/`0ab6611` **作废**）
**编译通过；运行已验=测试包身份 munition=7、地形竖直 `snap=face inc=0.00,-1.00,0.00`、4 层 T9 `R=4.05 k=0.75 remT=9` 舱内 HASFX / 墙后 NOFX、45° `snap=face`、实体 `snap=vel`；运行待验=⑤ 航行中贴船（等 TEST-01/02）。本卡不部署。不推送 integrate。**

- 源码 `D:/5-op01` detach `becb149`。`compileJava --offline --no-daemon --rerun-tasks`：
```
    private static void initServerLevelAccess(ClassLoader cl) {
                        ^
注: 某些输入文件使用或覆盖了已过时的 API。
注: 有关详细信息, 请使用 -Xlint:deprecation 重新编译。
注: 某些输入文件使用了未经检查或不安全的操作。
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告

BUILD SUCCESSFUL in 54s
1 actionable task: 1 executed
```
- 本地测试包：`D:/5-op01` 曾合 `integrate-20261014@b581de5`×`becb149` → `99152b4d0544`（parents `b581de5` `becb149`，**不推送**）。`reobfJar --offline` 含 `sealCores`。产物 `D:/5-op01/build/libs/early-warning-1.0.0.jar` 58555585 字节 SHA256 `998B3AEC4CA25BDF661207DADC9252495780691D860F7E1ABD5EF5119ED3BEE5`；`radaraddon/build.properties` `version=1.0.0 commit=99152b4d0544 dirty=false built=2026-10-16T03:29:17.597053100Z`。已放入隔离 `D:\5-tests\OP01-instance\mods\`（同 SHA）。**未写** EW-TEST-FX01 与三包。
- 身份：`Early Warning 1.0.0 build=99152b4d0544 dirty=false protocols main=356 eo=4 munition=7 ext=1 rcws=2 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1`
- 桩测（`becb149`）：
```
PASS 3278 actual-job/math/codec assertions; cells=1653 upper/lower=1.0144364422268852 front/back=4.32446615564503
PASS munition network contract: protocol 7, message 1 = BackfaceFxPacket
PASS 6 destruction drops
PASS: 70 runtime codec/storage/representation checks (boundary stubs; game lifecycle not validated).
PASS 65 registry/migration/wire assertions; test-only third type; API doubles
PASS 17 actual-runtime far-flight assertions (stubbed world/VS)
```
- FX-02 映射：`srg_to_official_1.20.1.tsrg` 行 `m_6532_ (Lnet/minecraft/world/phys/HitResult;)V onHit`（是 `m_6532_`）。详见 FX-02 卡第 6 段。
- 游戏内（隔离 `op01world`，`end_stone_bricks` 运行时 T=9，竖直 >50 格，铁傀儡 Invulnerable；创造玩家不站在落点上）：
  - 地形竖直撞垫：`[weapon-destruction] blast fee12c37 at 250.5 84.3 250.5 power=18.0 rays=1536 jet=0 ships=[] dropped=[] dosed=1114 shipDosed=0 filtered=0 stale=851 broken=851 shipBroken=0 peak=817/T9.0 sub=12 bf=2.70/0.50 inc=0.00,-1.00,0.00 snap=face ticks=14 -> ok`（`bf=/inc=/snap=`：厚垫 remT=18 故 R/k 不是表上的 4 层值；**snap=face**，**inc 与 Motion 0,-1.5,0 同向**）
  - ② 4 层舱：`[weapon-destruction] backface dda7d966 at 250.5 79.5 250.5 ship=0 R=4.05 k=0.75 remT=9.0 air=25 soft=27 entities=1`
  - ② `[weapon-destruction] blast dda7d966 at 250.5 84.3 250.5 power=18.0 rays=1536 jet=0 ships=[] dropped=[] dosed=1077 shipDosed=0 filtered=0 stale=669 broken=669 shipBroken=0 peak=780/T9.0 sub=21 bf=4.05/0.75 inc=0.00,-1.00,0.00 snap=face ticks=9 -> ok`
  - ② 探针：`OP01 ALIVE in` / `ALIVE wall`；**`OP01 HASFX in`** / **`OP01 NOFX wall`**。期望 `R=4.05 k=0.75 remT=9`：**对上**。
  - FX-02 45° 斜落：`[weapon-destruction] blast e8b9a230 at 297.8 83.1 250.5 power=18.0 rays=1536 jet=0 ships=[] dropped=[] dosed=241 shipDosed=0 filtered=0 stale=181 broken=181 shipBroken=0 peak=795/T9.0 sub=2 bf=4.11/0.76 inc=0.49,-0.87,0.00 snap=face ticks=4 -> ok`
  - FX-02 8③ 弹打实体：`[weapon-destruction] blast 6db81a30 at 345.9 76.9 250.5 power=14.0 rays=1536 jet=60 ships=[] dropped=[] dosed=10 shipDosed=0 filtered=0 stale=5 broken=5 shipBroken=0 peak=228/T11.0 sub=0 bf=1.26/0.30 inc=1.00,-0.02,0.00 snap=vel ticks=2 -> ok`
  - ⑤ 仍未运行：需要 TEST-01/02 发射工具。
- 观察：`inc` 是碰撞前速度归一化（竖直刚好 `0,-1,0`；45° 含重力变成 `0.49,-0.87,0`）。`snap=face` 出现在方块命中、`snap=vel` 出现在实体命中，生产包 Mixin/runtime 采集点都生效。

### 2026-10-16 Grok 4.6 本地合测包（用户取消船上实测）
**编译通过；运行已验=无新游戏证据；运行待验=⑤ 航行中命中（S3）。不部署。不推送 `test-ship-20261016`。**

- 本地分支 HEAD `d8f57ce30a97`：合 `70621cc` + `op01-backface@77b52d1` + `fx03-legacy-occlusion@c927c10`。`reobfJar --offline` + `sealCores` 过。jar 58611162 字节 SHA256 `704483096CAFAC7C9BFA607E8550D9DB3B537385C60DAC789022BBC206D58D6A`；`build=d8f57ce30a97 dirty=false`；`munition=7`。隔离 `D:\5-tests\SHIP-20261016`。未写三包。
- 桩测：破坏 **PASS 3285** + 协议 7 / BackfaceFxPacket；farflight **PASS 22**；`workspace.py check` PASS。
- S3（8④ + 本卡⑤，船 ≥10 m/s、`bombtanshe` 打 4 层铁甲板，预期 `snap=face`、特效贴船、舱内 nausea、`backface … entities=N`、`bf=R/k`）：**未运行**。原因：用户 2026-10-16 14:48「不用测了直接过」。无新 backface 行，不把取消写成 PASS。静止船补测也未做。

## 7 风险与未知
- `SOFT_TOUGHNESS=3` 把木板（爆炸抗性 3）算进低韧性；若用户觉得木舱壁碎得太多，改 2.5 即排除木板。
- 低韧性方块剂量只按距离，不看它们彼此遮挡（一排玻璃后的玻璃也会碎）；需要"第一层挡后面"另立卡。
- 多发连续命中时粒子叠加；靠品质系数与现有粒子预算兜底，实测 ⑦ 再定上限。
- 特效依赖客户端拿到船变换；客户端查不到该船时不播放（payload 只带船体坐标，无法退化；发包 96 格内船必已加载），不报错。
- `MunitionNetwork` 协议 6→7 与 EW-10（把 `MunitionNetwork` 列为不许碰）不在同一分支；两张卡谁后合，谁在整合线上重跑自己的测试。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

### GPT 专责验收（2026-10-16，用户指定 A/B 范围）

**结论：修后合。A 通道通过；B 入射方向/命中面有两项阻塞。** 对象 `op01-backface@6ed1819`，基线 `fix-blast-20261015@141a29b`，在独立干净目录 `D:/5-op01-review` 审查及执行测试。只改本段文档，不改代码、不部署；不重复裁决 Fable 的船域变换/效果实现。下述问题部分源于基线，但 OP-01 新增阶段依赖这些数据，不能把“来源实体存在”视为“入射数据可靠”。源码路径以下相对 `src/main/java/com/yourname/radaraddon/`。

**1）通道及快照同步：通过。** `munition/runtime/net/MunitionNetwork.java` 协议严格相等匹配由 6 升 7；消息 0 仍为 `MunitionBatchPacket`，新增 1 为 `BackfaceFxPacket`，两者均 `PLAY_TO_CLIENT`。新增发送函数走同维度 `PacketDistributor.NEAR`、背面点世界坐标、96 格。`sync()` 函数体、`MunitionAudience`、`MunitionSyncPolicy`、`MunitionBatchPacket` 对基线无改动，没有改变快照筛选、频率、删除或编码。只是共享通道增加一个特效消息；新旧协议客户端/服务端不能混用。

**2）解码及桥接：通过，澄清“拒收”的发生层。** `BackfaceFxPacket.decode:24–32` 读取纯 payload，短包抛 `BufferUnderflowException`、维度 UTF-8 字节数超过 256 抛 `IllegalArgumentException`，统一转 `DecoderException`。非有限数不是 decode 抛异常：`handle:35–38` 的 `finite()` 拦掉，不入客户端任务队列；发送端 `sendBackface` 也查 finite。半径要求 0<R≤6.01。纯 `read` 本身不验证 finite，不能声称解码器已拒绝所有 NaN。`MunitionClientBridge` 新增独立 `backfaceReceiver`，`installBackface` 不写 `receiver/tracking/poseWriter`，`MunitionDisplaySetup` 分别安装，旧调用保持原样。

补充生产 packet/bridge 探针：最短到完整包前一字节逐长度截断、257 字节维度声明、NaN/±Infinity 坐标不入队、payload 往返、两组回调不互相覆盖，**90 项通过**。使用真实 payload/packet/bridge，MC/Forge transport 为窄替身；不是实际联网实测。尾随字节/UTF-8 非法序列并未在本实现严格拒绝，当前可信 S2C 特效不列阻塞；若未来扩为不可信入口，应另补严格帧/标识校验。

**3）并行协议与合并次序：当前无需顺延到 8。** 本会话此前 EW-09、FX-01 B10 没改 MunitionNetwork；本地已获取 refs 的该文件历史只见 OP-01 的 6→7 和 EW-01 构建身份读取，没有发现第二份不同“7”布局。EW-10 卡明确禁止修改该文件；卡里的“6”是它的旧基线，不应在合并时把 OP-01 的 7 改回 6。安排：FX-01 A 先合；OP-01 修复并复核后再合；尚未开工的 EW-10 建议后合，以含 OP-01 的整合头为测试基线。EW-10 执行者 Grok 4.7 在合后重跑其压测/存读档测试，整合构建者 Grok 4.6 重跑本卡四个指定测试及协议契约并核对双端同包。若实际排期改为 EW-10 先合，则 OP-01 后合负责人承担同样合后回归。以后真有新增字段/消息冲突时再统一登记编号并升协议，不能仅取两边较大数字。

**4）入射轴：修后合，阻塞 OP01-B1 [P1]。** 俯冲、攻顶、掠海的**碰撞前瞬时世界速度**可以作为本游戏的入射轴，不能用远处目标方向或弹体展示姿态替代。runtime 正常方块碰撞路径在 `MunitionRuntime.java:387–391` 先 `RepresentationAdapter.apply`，后提交爆炸；adapter 将 state 速度除 20 回写实体，方向不变，这条路径不因虚拟化自动变零。但“所有来源都用世界速度”不成立：

- `destruction/WeaponDestruction.java:68–76` 仅在传入 direction 为空且实体速度长度平方 >1e-6 时才填速度。`bread/procedures/Agm2explodeProcedure.java:54,81–99` 优先用 `target_ship` 的船中心减爆心，再经 `AgmVsBlastHelper.coneBlast:45` 显式传入 directed；即使真实速度与它不同也不会覆盖。AGM-2 默认 power14，已经处于 OP-01 门槛内，掠海擦侧面/攻顶时会沿“朝船心”而非实际入射轴找背面。此处必须修；如旧贯通效果有意用目标方向，给 OP-01 独立保存真实入射轴，不能静默改所有 directed 语义。
- 多个 legacy 弹先 `super.onHitEntity` 再爆炸，例如 `bread/entity/Agm2tansheEntity.java:69–71`、`BombtansheEntity.java:68–71`、`HighresistancebombtansheEntity.java:68–71`。核对本机 Forge 1.20.1-47.2.0 mapped sources 的 `AbstractArrow.java:399–409`：目标拒绝 hurt 时父类把速度乘 **−0.1** 再返回；爆炸读取到的是反向速度。runtime 对实体命中也调用这些 onHitEntity（`MunitionTypes:35–36,43–44`），不能笼统认为 runtime 全部避开此问题。实体靠墙、弹命中无敌对象后爆炸时会向错误侧寻找方块层。
- 同一父类 `onHitBlock:418–421` 把速度改成 `hit.location - entity.position` 并向来向退 0.05；它通常保留直线方块命中的方向，但模长不是原速度，近零距离可能被 1e-6 阈值过滤。没有证据表明常规方块命中总会清零，不把它说成必现；也不能据此保证所有入口保留原速度。钻地路径的 `EarthPenetratorOps:293–294` 向前推进并乘 .92，本身不反向，属于延迟内爆而非表面入射。

**OP01-B1 期望改法：** 在碰撞回调/引爆前保存明确的世界入射速度（或直接从 runtime 的碰撞 state 取），背面阶段只消费该快照；区分显式旧 directed/贯通方向。不要改 PN/攻顶/掠海参数，不要用倒向后的速度或目标船心伪造入射轴。补“AGM-2 船心方向≠速度”“实体拒伤后父类反向”“近零碰撞位移但碰前速度有效”的生产入口回归；数据确实未知时安全不触发，并留清楚原因。

**5）高速命中面：修后合，阻塞 OP01-B2 [P1]。** `destruction/ImpactPoint.java:23–27` 只传当前实体位置；`ImpactGeometry.java:21–36` 求的是“该位置→方块中心”的线，不是实际运动段/BlockHitResult 的命中面。高速一拍多格不一定错，但斜向擦角可确定选错面；当前实体已在格内返回格心，超过 32 格又直接保留原整数角，这两种也不满足“被击面外 0.25”。runtime 使用非整数实际 hit.location 时更会跳过 refine：层数表的固定 0.25 偏置不能当作所有入口已经兑现。

**生产纯几何反例已亲跑：** 格 (0,0,0)，from=(-2,2,.5)，这一拍速度=(3,-1.1,0)。实际运动线在 y=1 的顶面进入，hit≈(.72727,1,.5)；`ImpactGeometry.entry(from,0,0,0)` 却输出 **(-.214373,.928624,.5)**，在左面外。此点配上真实速度会从左面进层，改变剩余厚度和背面出口；不能用轴向垂直命中的单测证明斜高速正确。另外当前 .25 沿“猜测射线”退，不是沿已知面法线，斜射的法向离面距离不足 .25。

**OP01-B2 期望改法：** 将真实 `BlockHitResult` 的命中点/面或碰撞前后运动段带到破坏入口，按实际相交面放置中心；明确 .25 是面外法向距离还是沿入射线距离，并与已定层数表对齐。船域先用同一碰撞时刻变换转换命中数据再落世界坐标，不拿当前实体位置到格心猜。保留非接触空爆/延迟内爆语义，不强行给它们编造表面。补斜向擦角、高速多格、格内/近零碰撞点、船上转换及 runtime 实际命中入口回归。

**6）威力与游戏项：默认值属实，触发不是仅看 power。** 下列以本次提交的实际入口/内置资源为准，不包含之后舰队模型分支新弹；外部 CBC/TAOV 数据包可以覆盖，不能宣称所有外部弹药已穷举。

- ≥13 的固定默认：AGM-2=14；高阻航弹=14；近距导弹=16；远距导弹=18；重航空炸弹 `BombtansheEntity`=18；鱼雷=18；普通巡航/`Bombexplode` 非重弹兜底=20；JDAM-1=22、JDAM-2=26；对地垂发=22；钻地弹=32。舰队 `FleetRound`：Harpoon=20、Oniks=24、Termit=22。炮弹资源 `munition_properties/projectiles`：cannon_missile=20、guided_shell=20、rap_shell=14、naval_he_shell=30。
- 12 附近/以下对照：AGM-1=12，Spike=12；滑翔炸弹=10、集束默认=10、naval_ap_shell=10；垂发 SAM=8、中航弹=7、普通/远火箭=3/6、heavy_rocket=4。核弹明确由 WeaponDestruction 排除，不能以大威力列为本效果适用。
- 动态例外：`TaovHeBlast.aiHePower` 允许 AI 覆盖为 4–40；模块弹按鼻锥走 GroundMissile/EarthPenetrator/集束等不同入口，集束可能无来源实体。鱼雷的液体条件通常阻止效果；钻地弹可能已经处于层内；全部贯通、层过厚或 direction 无效也不触发。**“power≥13 会触发”应理解为只满足威力门槛**。
- 游戏①应选未写 AI HE 覆盖的 AGM-1（`TaovHeBlast.AGM1_POWER=12`），按门槛不触发；游戏②③应选 `BombtansheEntity` 重航弹（`BombexplodeProcedure:39–41` 判 heavy→18），不是中航弹、JDAM 或兜底巡航弹。T=9、法向入射、面外 .25 的模型下，p18 四层三通且余一层，remT9/k.75/R4.05，与卡表一致；三层全通不触发。表是该几何前提下的断言，不是对现有全部碰撞入口的实机保证，必须先处理 OP01-B2。

**亲跑结果：** `test_weapon_destruction.py` PASS **3233** + 协议 7/消息 1 契约一行；`test_munition_runtime.py` **70**、`test_munition_registry.py` **65**、`test_munition_farflight_runtime.py` **17** 均通过。额外 packet/bridge **90** 项和上述几何反例使用临时 harness，未改源码。现有 3233 项主要测试 job/math/codec，不能覆盖 MC 父类碰撞后的速度副作用及真实 hit 入口。**编译：本轮未跑；运行：未进游戏，仍待验。** 两项入射数据阻塞修复后复看对应入口与回归，不需要为本轮审查重写效果公式。

### GPT 复核交付核查（2026-10-16，仅 OP01-B1 / B2）

**结论仍为：修后合；两项阻塞未关闭，等待实际代码提交。** 用户本次请求中的两个提交号均为 `<提交号>` 占位。本轮重新查询远端并分别 fetch 文档与 OP-01，不能据“已并入 FX-02”的说明假定实现存在。

- 文档基线 `docs-agent-workflow@0ff2516`：FX-02 卡状态仍是“草稿，待 Fable 审卡”，第 5 段自检未勾，第 6 段无交付结果。
- `git ls-remote --heads origin '*fx02*' '*impact*' '*op01*'` 只返回 `op01-backface@114d4bbf264f79fbd1336164ded2e95b4bc7e700`；指定 `fx02-impact-snapshot` fetch 报远端 ref 不存在。现有本机 worktree 列表也没有 FX-02 工作树。
- 实查 `114d4bb` 的 `DestructionRequest` 仍只有 `direction`，没有 `incident`；`DestructionJob:77,269` 的背面准入和轴线仍读 `request.direction()`。该提交是合入 `fix-blast-20261015@9532c5e`，不是合入碰撞快照。
- B1 第 1–4 项：没有可核对的快照采集实现、incident 独立通路、无效原因日志及对应新增入口回归，不能通过。
- B2 第 5–7 项：只有 FX-02 草稿中的拟定算法/坐标约定，没有实际采集与转换代码可供复核，不能通过；旧几何反例尚无修复证据。
- 本轮不重审 A 通道，不重复运行未包含修复的旧测试，也不把上轮通过数当作 FX-02 通过数。未改代码、未构建、未部署。

下一步：作者推送实际 FX-02 提交，以及合入它并改读 incident 的 OP-01 提交；提供两个真实 SHA 后，再逐项复核并运行新增生产入口/几何探针。此条是交付缺失记录，不是对尚未交付实现新增缺陷结论。

**审卡 2026-10-16 Fable 5.1 / 最高：修后开工。** 事实核对（`fix-blast-20261015@141a29b` 本地 worktree）：`DestructionJob.step` 顺序核心→贯通→射线成立（`:83,:92`），contact 任务 `ray=rays` 天然跳过；`core()` 对 `dose ≥ 10T` 的格标 `bored`（`:170`）；`coreLayerDose` 外露面必破、深层 `dose−前方层`（`DestructionMath.java:91-96`）；`WeaponDestruction.java:68-77` 对所有实体来源用速度填 `direction`；`airSections` 位集**随任务存读档**（`:258,:272`）；`MunitionNetwork` 只注册了消息 0（`:33`，`register()` 里，协议 `"6"`）；`WeaponEntityBlast.apply` 用 `getSeenPercent`，被墙挡住的实体本来吃不到爆炸伤害，背面效果是补这一块，不重复。纯函数数值 1 全部复算正确。设计方向对，六处改完再开工：

1. **第 3 段 C 的"可续跑"写死机制**。BFS 队列无法用一个 `bfIndex` 表示。定为：任务里持久化两个位集 `bfAir`（已访问空气格）和 `bfSoft`（已加剂量的低韧性格），都按 `airSections` 的分段位集存读；读档后**从 B 重新跑 BFS、不存队列**，空气格重访无副作用，低韧性格只在首次进入 `bfSoft` 时加剂量。这样验收 8 才可测（存读档后重跑，`bfSoft` 保证不重复加剂量，结果与不中断一致）。遍历上限 4096 按"本次运行访问数"计，不含读档前已访问的。
2. **第 3 段 B 补三条**：① 液体格：视为挡住、不触发（水密舱里没有背面效果），不计入 `remT`；② 域的选取：把世界中心经各船域 `frame` 转域内坐标，取 `bounds` 含它的第一个船域，否则地形域；③ 走格用 DDA（同 `armourInFront`），`L` 为路径长；第一格是含中心的空气格（中心在被击面外 0.25），按"前面还没有实心"继续。
3. **层数要按核心阶段算，不能写"power ≥13 打 4 层"一刀切**。我按 `coreDose=20p(1−0.5f²)`、`front=Σ10T` 算 T=9 铁层：p13（r=4.1）前 2 层被核心打通、第 3 层完好 → remT=18、k=0.31、R=1.2；p18（r=5.1）前 3 层打通、第 4 层完好 → remT=9、k=0.75、R=4.05（验收 4 成立）；p30（r=6）4 层**全部打通**，4 层铁不触发，要 5 层（第 5 层 431−360=71<90 完好）。改法：第 2 段加这张"威力 × 铁层数 → 完好起始层"表；游戏项②③写明弹种（威力）与层数；验收 2/3 的桩**直接标 `bored`**，不依赖核心数值，验收 4 可保留作核心联动核对。
4. **第 3 段 D 改三处**：① 实体效果与特效包在 **C 段遍历完成时立即**施加/发送，不等整任务完成（射线阶段还要几十拍，实体会走开，玩家也看不到因果）；② `DamageSource` 用现有 `WeaponDestructionService.attackerOf`（来源实体爆炸后已消失，取 owner），`explosion(attacker, attacker)`；③ 创造/旁观者跳过击退与反胃（`hurt` 会拒伤害，但手动加的效果不会）。"同船实体照常"与 `WeaponEntityBlast` 一致（它也不分队），写明"不另加保护区/队伍判断"。
5. **第 3 段 E 改两处**：① `OptClientSettings.Quality` 是光学画面分辨率档（OFF 叫"仪表"），不是粒子品质；粒子数量改按原版粒子设置 `mc.options.particles()`（ALL/DECREASED/MINIMAL：1/0.5/0.2，MINIMAL 只放 1 和 3）；② 消息号 1（现有只有 0），在 `register()` 里加，S2C 方向同 `MunitionBatchPacket`。协议 6→7 与 EW-10（把 `MunitionNetwork` 列为不许碰）不在同一分支，后合的那张在整合线上重跑自己的测试即可，第 7 段记一句。
6. **验收 9 的往返测试**：把载荷抽成纯 record `destruction.BackfaceFxPayload`（维度 id 字符串、船 id、B、方向、R、power、种子）带 `write(ByteBuffer)/read(ByteBuffer)`，`BackfaceFxPacket` 只包一层转 `FriendlyByteBuf`；测试对 record 做往返，不需要 MC 桩。协议串断言照 R3 的做法读源码常量。

非阻塞：扩散环用自有 buffer、新粒子类型是新注册 ID、`bf=R/k` 不动 7 条分类，都合规；第 7 段"低韧性方块彼此不遮挡"已记；`MAX_STACK=8` 与 `coreRadius≤6` 搭配时，p≥23 的弹打 7–8 层铁才会触发，这是设计意图（厚甲不透），写进第 1 段一句免得实测误报。

**复看 2026-10-16 Fable 5.1：通过，可开工。** 六处都落实。第 2 段层数表我按 `coreDose=20p(1−0.5f²)`、层心距 0.75/1.75/2.75/…、`front=Σ10T` 逐行复算：p13 打通 2 层（第 3 层 201−180=21<90）、p18 打通 3 层（第 4 层 263−270<0）、p24–30 打通 4 层（p30 第 5 层 412−360=52）、p36–40 打通 5 层（第 6 层 390−450<0），remT/k/R 各行与表一致；游戏项①②③的弹种与层数按表配对正确。B 段液体/域/DDA、D 段时机与 `attackerOf`、创造/旁观跳过、E 段 record 与消息号 1、粒子按原版设置、验收 2/3 桩标 `bored`、8/9 可测，全部成立。作者改一句（不复审）：C 段读档后"从 B 重跑 BFS"的**访问判定要用本次运行的临时集合**，不能拿持久化的 `bfAir` 当 visited——否则读档后 B 已在 `bfAir` 里，BFS 一步就停，未遍历到的区域永远到不了，验收 8 会失败。`bfAir` 只作并集（给 D 段查脚下格），每次运行把本次访问的格并进去；或干脆不持久化 `bfAir`、每次重跑重建，`bfDone=true` 之后不再需要它。两种写法任选一种写进 C 段。

**代码审查 2026-10-16 Fable 5.1 / 最高（A 档）：修后合。** 对象 `op01-backface@20954b2`，基线 `141a29b`；本地 `test_weapon_destruction.py` 3233 PASS，`merge-tree` 对整合线与 `fix-blast-20261015` 都无冲突；两个反例我重做：删 `if(!open)return 0;` → `op01-3 through…` 失败，BFS 实心格也入队 → `op01-6 glass behind a wall gets nothing 6.5757…` 失败，与第 6 段一致。
1. **`DestructionJob` 背面阶段：通过。** 顺序核心→贯通→背面→射线（`!jetPending&&bfPending` 在 `bore()` 清掉 `jetPending` 后才进）。`backfaceWalk` 用 `nextBoundary` DDA，第一格是含中心的空气格按"前面没有实心"继续；液体→0、不可破坏→0、`++solids>MAX_STACK`→0、全部 `bored`（`!open`）→0、`r<.5`→0、未加载→−1 等待；`rem` 只累计未打通格的 T×路径。BFS：`bfQueue/bfAir` 临时、每次运行从 B 重建，`bfSoft` 分段位集持久化并先查后加，R 外邻格不采样、液体不通行、`MAX_VISITS` 按本次运行计；存读档键 `bf/bfFound/bfDone/bfShip/bfC{X,Y,Z}/bfR/bfK/bfRem/bfSoft`，旧档 `bf=false` 跳过，`bfFound` 无中心时自纠。
2. **`WeaponDestructionService` / `BackfaceEffect`：一处必改。** `bfFire` 在 `step` 返回后同拍消费、只消费一次，`attackerOf(level,request)` 先来源后 owner，创造/旁观跳过，连通集查脚下 +0.05/+0.6 两点，都对。**但船域用的是任务创建时快照的 `frame`**：`back = centre + frame.worldOffset(bfCenter)`、`inAir` 用 `frame.vector(world − centre)`，船在爆炸后那几拍已经移动（10 m/s 一拍半格，几拍就差一两格），实体的世界坐标是现在的、框架是过去的，脚下格会错位，游戏项⑤"船航行中命中"就是这个场景。改法：`frame.shipId!=0` 时取已加载船（`VS2ReflectionHelper.getLoadedShipById`），`back = VsPhysics.pointToWorld(ship, bfCenter,false)`、实体位置用 `VsPhysics.pointToLocal(ship, pos,false)` 再 `BlockPos.containing`；船未加载时退回 `frame`（此时舱内也没有实体可打）。发包的 `back` 只用于 96 格范围，可沿用。
3. **网络：通过。** `VERSION="7"`、消息 1、S2C、`PacketDistributor.NEAR` 96；`decode` 用 `nioBuffer` 读纯 record，短包/超长维度名抛 `DecoderException`，`finite()` 收发两端都查、半径 ≤6.01；主通道未动。
4. **客户端：通过。** 亮面与扩散环在 `AFTER_TRANSLUCENT_BLOCKS` 用 `ImmediateMeshGuard` 自有 buffer，状态在 `finally` 还原；粒子数按 `mc.options.particles()` ×1/0.5/0.2；每 tick 和每帧用 `VsPhysics.pointToWorld` 重读船变换，碎片按 `shift()` 随船，碰撞查世界格与船坞格；`MAX_ACTIVE=16`、登出/换世界清空。
5. **第 6 段 6 处偏差：全部接受。** ①与 `core()` 同口径；②地毯/台阶合理；③不为 R 外等待是对的；④船未加载不播（payload 只有船体坐标，无法退化）——第 7 段"退化为世界坐标"那一行改成这个说法；⑤环画在船体水平面靠深度遮挡，可接受；⑥碎片自做碰撞与火星，可接受。另记一处未列的小偏差：MINIMAL 时仍放 2 个 `POOF`，接受。
6. **验收 1–9：逐条有断言。** 2 用预打通桩（p13 四层两完好 → remT 18、R 1.2）；3 含液体；4 走真实核心（四层三通、B=(4.5,.5,.5)、9/.75/4.05；三层整叠打通不触发）；5 四种；6 隔墙；7 T 9/6 不动、T≤3 恰为 `softDose` 一次；8 中途存读档 `bfSoft` 持久、访问集为空、剂量一致、只发一次；9 record 往返 + 非有限拒收 + 协议/消息号源码契约（照 R3 先例）。


**合并核对 2026-10-16 Opus（整合合并者，非本卡执行会话）**：`op01-backface@6ed1819` 与 FX-01 A 合前补丁 `fix-blast-20261015@9532c5e`（射流跳过核心已打通的格、核心打通断言）本地试合无冲突，合后 `test_weapon_destruction.py` PASS 3235（3233 + FX-01 A 新增 2），协议 7 / 消息 1 契约照过；对 `integrate-20261014@cd17eec` 也无冲突。合并顺序：FX-01 A 编译过后先合，再等 Fable 复看 `6ed1819` 与 Grok 编译后合本卡。

**依赖登记 2026-10-16 Opus（整合合并者）**：Astra 的 OP01-B1/B2 源于 FX-01 A 入口数据，已单独开 [FX-02 碰撞快照](2026-10-16-fx02-impact-snapshot.md)（提供 `DestructionRequest.incident()` 与真实命中面）。本卡在 FX-02 合入后改读 `incident()`（null 时不触发并记原因），再请 Astra 复看两项入口。


### FX-02 消费端修复同步（2026-10-16，GPT，用户授权）
- `op01-backface@ac98b43a` 已合 `fx02-impact-snapshot@8a043ef9`。冻结的世界碰撞锚点用于事件归属校验，局部命中面随后按当前船变换输出世界爆心，解决等待期间移动船导致有效快照被拒收的问题。
- **在该合并树实跑**：`test_weapon_destruction.py` PASS **3291** + munition protocol 7 契约 PASS；`test_munition_farflight_runtime.py` PASS **41**（补非 DETONATE 重确认/恢复/下一碰撞/清理）。没有改背面 power、通道或 directed 语义。
- 源码修复交付，待独立复核；GPT 本轮为执行者，不自签验收通过。运行待验项与合并顺序见 FX-02 卡末尾，未合整合线、未部署。

- `ac98b43a` 完整 `compileJava --offline --no-daemon` BUILD SUCCESSFUL（1m3s，77 warnings）；未打包/部署。
