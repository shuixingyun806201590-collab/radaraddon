# OP-01 装甲背面崩落与超压

> 给执行者：这张卡就是你的提示词。第 3 段设计已定（用户 2026-10-16 拍板），照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 报告与事实不符、删验收、没推送说推送，扣分比返工重。效果图：https://claude.ai/artifact/PXCqiwy6ZXH1eaVkxSukRx（私有，用户可截图转交）。

- 状态：草稿，待审卡
- 来源：用户 2026-10-16 提出"超压机制"，Opus 出设计与效果图，用户确认：软目标 = 人和生物 + 软方块；触发门槛威力 13；打自己的船也照常伤人
- 执行：Claude Opus 5.5 / 最高（写代码与纯函数/任务级测试）；编译与游戏实测：Grok 4.6 / xhigh；允许替代：无
- 准入：执行者能推送 GitHub；编译者能在 D:/5 `compileJava --offline` 并进复制实例
- 审卡：Claude Fable 5.1 / 最高（写卡人是 Opus，必须给 Fable 审卡）；代码审查：Claude Fable 5.1 / 最高（A 档：破坏模块 + 新网络包）；专责验收：无
- 基线：`fix-blast-20261015@141a29b`（FX-01 A 支最终版，未合整合线前在其上叠）｜分支名：`op01-overpressure`。FX-01 A 合入整合线后改为 rebase/merge 到整合线
- 部署：本卡不部署；审查通过、FX-01 已合后合整合线，随下一次部署
- 相关技术卡：[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（世界坐标爆心、整格计剂量、船域等待上限、trace 一行——全部保留）
- 不许碰：FX-01 已定数值（48、衰减、capRay、核心半径/剂量/按厚度、射流预算、预算 45 ms）；`AiCombatMass` 扣血（见第 3 段 G）；已有注册 ID；主通道 `RadarAddonNetwork` 的消息编号与协议号

## 1 目标与玩家可见结果
威力 ≥13 的武器命中装甲**没有打穿**时，装甲背面喷出一束灼热碎片，超压在舱内扩散到半径 R：R 内的人和生物受伤、反胃、被推开，玻璃/羊毛/灯/木头这类软方块碎掉；R 外只晃一下。打穿时不出现这些，由爆炸本身从洞里灌进去（FX-01 已做）。
看得见：背面烧红一块 → 崩落锥（橙黄→灰，落地即停）→ 半透明超压环 → 软目标受损 → 舱内烟尘落灰。日志该发 `[weapon-destruction]` 行多出 `op=R/k`。

## 2 已证事实（基线 `fix-blast-20261015@141a29b`）
- 破坏任务顺序：`DestructionJob.step` = 殉爆准备 → 船域解析 → secondary → （射线全部完成后）提交阶段；射线阶段前依次是**直击核心** `core()`（`corePending`）与**射流** `bore()`（`jetPending`）。
- 直击核心：半径 `DestructionMath.coreRadius(p)=clamp(1.5+0.2p,2,6)`；`armourInFront` 沿弹道往回量 Σ10T×路径；`coreLayerDose`：外露面必到破坏线，更深的格 `coreDose−前方装甲`。打通的格 `bored=true`。
- 弹道方向：`WeaponDestruction.submitChecked` 对**所有**有实体来源的命中，用弹体世界速度填 `request.direction()`（`directional=0` 的普通高爆不受影响）。船域里用 `frame.vector(dir)` 转船体系。
- 格子快照：`DestructionCell` 有 `toughness`（CBC 韧性）、`hardness`、`fluid`、`shape`、`bored`；`service.sample` 返回 null 表示要等区块（必须 `waits++` 并下一步重试）。
- AI 船血量：`BombexplodeProcedure` 等在爆炸时已调用 `AiCombatMass.onBurst`（≥15 威力记 18% 基线质量），与本卡无关，**本卡不再追加扣血**（否则三重计）。
- 网络：特效包放 `munition/runtime/net/MunitionNetwork`（通道 `radaraddon:munition`，现协议 `"6"`，消息 0 起）；主通道 `RadarAddonNetwork` 不加消息。
- 现有爆炸视觉：`WariumBlastFx` 经主通道发 `WariumBlastFxPacket`，本卡不改它。

## 3 设计（定死）
**A. 纯函数 `destruction.OverpressureMath`（顶层类，无 MC 依赖，测试直接调）**
- `MIN_POWER=13`；`SOFT_TOUGHNESS=3`（玻璃、羊毛、灯、木板、按钮、多数小部件；铁 9、石 6 不算）；`MAX_STACK=8`。
- `k(remT,p)=max(0.3, 1−remT/(2p))`，`remT` = 轴线上未打通装甲的 Σ韧性×路径。
- `radius(p,k)=min(6,0.3p)·k`。
- `entityDamage(p,d,R,k)=(4+0.8p)·(1−d/R)·k`，`d>R` 为 0。
- `softDose(d,R,k)=40·k·(1−d/R)`（够碎韧性 ≤3 的格：破坏线 10T ≤ 30），`d>R` 为 0。
- `fragments(p)=min(120,40+4p)`。

**B. 触发与背面点（`DestructionJob`，在核心之后、射流之后、射线之前，新阶段 `overPending`）**
- 条件：`request.source()!=null`、`profile.power()≥13`、`request.direction()` 非零、非 contact/refused 任务（同核心：放在 `ray<rays` 分支之后）。
- 对**撞击点所在域**（第一个含撞击点的船域，否则地形域）沿弹道从撞击点往里走，最多 `MAX_STACK` 格：逐格 `service.sample`（null→等待重试）；
  - 遇到实心且**未打通**（`!bored`）的格：累计 `remT += T×L`；遇到不可破坏格：本次不触发（基岩后不算超压）；
  - 遇到第一个**空气**格且其前面至少有一格实心：该格中心为背面点 `B`，停止；
  - 若走过的实心格全部 `bored`（=击穿）或走满 `MAX_STACK` 仍在实心里：不触发。
- 触发时在任务上记 `opCenter`（域内坐标）、`opDomain`（船 id）、`opR`、`opK`，存档键 `op`/`opX/Y/Z`/`opShip`/`opR`/`opK`/`opIndex`。
- `k` 与 `R` 按 A 段算；`R<0.5` 视为不触发。

**C. 软方块（同一任务、同一阶段，逐格推进）**
- 以 `B` 为起点在同域做**空气连通**广度遍历（6 邻接），只走空气/液体以外的空格，半径 ≤R；遍历队列与已访问集存在任务里（可续跑，存档 `opIndex` + 已访问用位集，同 `airSections` 的做法）。
- 每个被访问空气格的 6 邻居若是实心、`toughness≤SOFT_TOUGHNESS`、非不可破坏、非液体：`cell.dose += softDose(d,R,k)`（d 为格中心到 B）；**不标 `bored`**，交给原提交流程（保护过滤、掉落规则照旧）。
- 硬方块（T>3）不加剂量。遍历上限 4096 格，超出停。

**D. 人和生物（服务端，任务完成时 `WeaponDestructionService` 调 `Overpressure.applyEntities`）**
- 在 `B`（转世界坐标）周围 R 的 AABB 内取 `LivingEntity`（含玩家，含自己人——用户定"照常伤"）；只算其脚下格在 C 段**连通集**里的（隔一道墙不算）。
- 伤害 `entityDamage`，伤害源 `level.damageSources().explosion(sourceEntity 或 null, owner 或 null)`（owner 从 `request.owner()` 取）；击退 0.4×弹道方向（水平分量）；`MobEffects.CONFUSION` 时长 `60+40·(1−d/R)` tick。
- 创造/旁观模式玩家照原版规则免伤。每个实体每次命中只算一次。

**E. 特效（客户端）**
- 新 S2C 包 `munition/runtime/net/OverpressureFxPacket`：维度、船 id（0=地形）、域内 `B`、域内方向、`R`、`p`、种子。`MunitionNetwork` 协议 `"6"→"7"`，新消息编号接现有最大号 +1（执行者先读文件确认）。发给 B 周围 96 格内玩家。
- 客户端 `client/fx/OverpressureFx`（顶层类）按效果图分层，**全在船体坐标里**（每帧用船当前变换转世界，船动特效跟着动）：
  1. 背面烧红：`spall_glow` 发光方片，+1–4 tick 淡出；
  2. 崩落锥：自定义粒子 `radaraddon:spall_fragment`（新注册粒子类型 + provider + 2×2 贴图），数量 `fragments(p)`×品质系数，半角 35°，速度 7–19 格/秒，重力，碰方块即停并冒一缕烟，颜色按寿命橙黄→橙→灰；
  3. 超压环：`pressure_ring` 平面环，在 `RenderLevelStageEvent` 里用**自有 buffer** 画，+1–10 tick 扩到 R 后淡出；原版 `POOF`×12；
  4. 烟尘：`CAMPFIRE_COSY_SMOKE`×10 慢速 + `WHITE_ASH`；余火：`SMALL_FLAME`×6 落在碎片停住处；
  5. R 内的本地玩家：耳鸣音（原版 `ENTITY_GENERIC_EXPLODE` 低音调 + 静音淡入淡出）+ 0.3 秒轻微抖屏。
- 粒子总量受现有 `OptClientSettings` 品质控制；品质 OFF 只放 1 和 3。

**F. 日志**：`DestructionTrace` 行追加 `op=R/k`（未触发为 `op=-`）；不改 7 条结论分类。

**G. 明确不做**：不追加 AI 船扣血；不改直击核心/射流/标定；不做非武器来源（殉爆、接触）的超压；不做空中近炸的超压（无装甲面）；不做跨船（超压只在 B 所在的域）。

## 4 验收（不许删改；要改先在卡上申请）
`tools/ai/test_weapon_destruction.py` 增加以下断言（调用真实 `OverpressureMath` 与 `DestructionJob`，桩世界）。**交付时演示：去掉"已打通则不触发"的判断后第 3 条失败；去掉连通遍历改为球内全算后第 6 条失败。**
1. 纯函数：`k(0,13)=1`、`k(18,18)=0.5`、`k(1000,18)=0.3`；`radius(18,0.5)=2.7`、`radius(30,1)=6`；`entityDamage(18,0,4,0.75)=13.8`、`d>R` 为 0；`softDose(0,R,1)=40`；`fragments(13)=92`、`fragments(30)=120`。
2. 门槛：威力 12 未打穿 → 不触发；威力 13 未打穿 → 触发（`opR>0`）。
3. 击穿不触发：轴线上实心格全部被核心/射流打通 → 无 `op`、无软方块剂量、无实体伤害。
4. 背面点：4 层铁（T=9）、威力 18、弹道 +x → `B` 在第 4 层后的第一格空气，`remT=9`，`k=0.75`，`R=4.05±0.01`。
5. 无来源 / 无方向 / contact 任务 / 基岩在前 → 不触发。
6. 隔墙：B 与一软方块之间有一道完整硬墙（T=9）→ 该软方块剂量为 0；同距离同侧无墙的软方块剂量 >0。
7. 只伤软方块：R 内 T=9 的格剂量不增加；T≤3 的格按 `softDose` 增加。
8. 存档：触发后在遍历中途存读档，结果与不中断一致（同现有"mid-ray restart invariant"写法）。
9. `MunitionNetwork` 协议串为 `"7"`；`OverpressureFxPacket` 编解码往返一致。
- 编译：Grok 4.6 本机 `compileJava --offline` 输出贴第 5 段；合入前 `reobfJar --offline`（含 sealCores）。
- 游戏内（复制实例，不碰三包）：①AGM（威力 12）打 4 层铁 → 无崩落（门槛）；②威力 ≥13 弹打 4 层铁舱壁，舱内放人/村民、玻璃、羊毛、木板、铁块 → 背面崩落锥与超压环可见，R 内人受伤反胃被推开、软方块碎、铁块不动，R 外不受影响；③同一弹打 1 层铁 → 击穿、无崩落；④隔一道墙的人不受伤；⑤船在航行中命中，特效贴着船；⑥日志该发有 `op=R/k`；⑦帧时间：单发和 4 发连射各记一次，无明显卡顿。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] `test_weapon_destruction.py` 全过（数量）；两个反例演示输出
- [ ] 新注册的粒子类型、贴图、协议号写进第 6 段

## 6 结果（执行者填）

## 7 风险与未知
- `SOFT_TOUGHNESS=3` 把木板（爆炸抗性 3）算作软目标；若用户觉得木舱壁碎得太多，改成 2.5 即排除木板。
- 软方块剂量 `40·k·(1−d/R)` 只按距离，不看视线遮挡里的软方块本身（例如一排玻璃后面的玻璃也会碎）；如需"第一层软方块挡后面"，另立卡。
- 粒子数量在多发齐射时叠加；靠品质系数与现有粒子预算兜底，实测 ⑦ 再定上限。
- 船体坐标下的特效依赖客户端拿到船变换；船刚卸载时只放不贴船的简化版（不报错）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
