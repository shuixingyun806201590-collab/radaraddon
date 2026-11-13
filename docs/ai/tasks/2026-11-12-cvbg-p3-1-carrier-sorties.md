# CVBG-P3-1 AI 航母战斗群最小切片：航母 + 护航编队，虚拟弹射出动、打点、回舰尾虚拟回收

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**待用户排期**（Fable 5.2 审卡驳回，见 §8.1；用户 11-13 裁定见 §0，拆分见 §0.1；排期前不送复审、不编码）
- 来源：策划卡 [PL-017](../plans/PL-017-cvbg-transition-carrier-group-20261112.md) P3（§6 P3、§6.0 "P3-1" 条、§7.2 用户 11-12 同意"P3-1 先做虚拟弹射/回收，与 P1 并行"）
- 执行：Claude Opus 5.5 / 高（CVBG 会话 session_01AcTM7N5CF8tNpLYrLo5bzp）；允许替代：Grok 4.7（本机）
- 准入：能推送 GitHub；能跑 javac 离线测试；能用 mapped Forge/Create/VS 类路径做本卡文件的类型检查（TAOV 类不在该类路径里——涉及 TAOV 的文件只能替身编译，须在第 6 段写明）
- 审查：审卡 + 审代码均为 Claude Fable 5.2 / 最高（独立子会话）
- 构建负责人：Grok 4.6（整合后 `reobfJar --offline` + sealCores）；本会话不构建、不部署
- 基线：`integrate-20261014@0509ec8e`｜分支名：`feat/cvbg-p3-1-carrier`
- 部署：本卡不部署
- 相关技术卡：[TK-016](../../../工作经验/tech/TK-016-vs-contraption-transition.md)（不变量 8、15–21；坑 9–11）、[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)、[TK-014](../../../工作经验/tech/TK-014-campaign-air-ai.md)；经验 [舰船 AI](../../../工作经验/lessons/ship-ai.md)、[静态锁](../../../工作经验/lessons/vsphys-static-ownership.md)、[建好就删](../../../工作经验/lessons/siege-tank-rebuild-loop.md)
- 不许碰：钉哈希 5 类；`AiRwrSense` 以外的辐射源表（感知守卫）；`ShipOrder` 序号（存于核心 NBT）；战役 `CampaignUnit`/FLOWN 表；`RadarAddonNetwork` 主通道；已有 Registry ID / NBT 键 / SavedData

## 0 用户裁定（11-13，经整合会话转达）
1. 机库来源：用户原话"还不一定先做这个"——**P3-1 先不排期、不编码**；机库口径（命令声明 / 实物机库）暂不定。
2. 弹药：**有限携弹，打完必须返航补弹后才能再出动**（不沿用 GA 虚拟弹的无限火箭/机炮与 AGM 定时补）。
3. 预算：**单独计数**，全服最多 1 个航母编队、在空舰载机最多 2 架，**不占战役 `live_limit`**。
4. 阵营：**首版中立测试**，只打指定点，不和任何人交战（舰船 AI 不交战、飞机只对指定点开火；不进 `AirSupportHulls`，IFF/黑板取值须在重写时写死）。

### 0.1 拆分（审卡 M8 建议，排期后按此重写）
- **P3-1a 编队 + 旗舰钉航母（不带飞机）**：中立编队、`fleets()` 旗舰指定、"旗舰先解"抽纯函数并对战役舰队做逐项回归。
- **P3-1b 出动/回收**：有限携弹 + 返航补弹、新增 GA 进场阶段（审卡 B2）、确认/接管失败计失败并退避（B3）、独立预算、账本幂等（M1）、航母/护航消失与崩溃遗留清理（H3/H4）。
- **ShipDriver 回池清理**：已另开小卡 [CVBG-SD-1](2026-11-13-cvbg-sd1-shipdriver-pool-reset.md)，不在本卡。

## 1 目标与玩家可见结果
PL-017 P3 最小切片（用户 11-12 同意先做虚拟弹射/回收）：
- 管理员 `/radar_ai carrier spawn <机数N> <打击点x z>`：在面前海上刷出 1 艘"航母"（首版用 jar 内唯一舰船蓝图 `default:xgetl` 代用船体）+ 2 艘护航（同蓝图），三艘成一个编队，航母为旗舰、护航在两侧阵位跟随。
- 航母每 90 s 若在空飞机 < 2 架、机库 > 0：从舰艏前上方"虚拟弹射"出 1 架对地攻击机（jh17 默认），带舰速 + 55 m/s 初速；飞机去打打击点，打完返航到舰尾后方进场点，进入回收圈后"虚拟回收"——回 TAOV 池，机库 +1。
- 回收窗口内航母锁直航定速（不转弯），护航照常跟随。
- `/radar_ai carrier status` 显示：机库、在空、已损失、出动/回收计数；`/radar_ai carrier clear` 解散（在空飞机回池，编队交还）。

## 2 已证事实（文件:行号；前缀 `R/` = `src/main/java/com/yourname/radaraddon/`；"子调研"= 子代理读源码给出，本卡作者抽查标 ✓）
- 舰船驾驶：`ShipDriver.PILOTS` 为按船号排序的 TreeMap，每 tick 按此序遍历，注释写明"旗舰（编队最小船号）先航行" ✓`R/ai/ship/ShipDriver.java:48-49,66`；`fleets()` 无主船按 `CampaignAiPilots.zone(sid)` 分组，`lead = list.get(0)`（最小船号）✓`:226-262`；`DOWN/OFF` 按船号，只在停服清 ✓`:51-52,349`；接管须船上有 ai_helm 或 ship_ai_core（子调研 `ShipHelm.java:21-25`）。
- 编队：`ShipFleet.MAX = 6`，楔形槽位后 260 m、侧 220 m（子调研 `ShipFleet.java:12-13,19-25`）；护航无目标时打旗舰目标、旗舰带护航时航速被 `suggestedSpeed` 封顶（子调研 `ShipPilot.java:151,175`）。
- 规划分支链：撤退 → HOLD → GOTO → FOLLOW → 巡逻/编队 → 交战 ✓`R/ai/ship/ShipPlanner.java:43-57`；`/radar_ai ship` 只有 list/show/off/on（子调研 `ShipCommands.java:32-39`）；非战役船的 `ShipCampaignPolicy.legal*` 恒假（子调研 `CampaignAiPilots.java:117-130`）。
- 刷船：jar 内舰船蓝图只有 xgetl（子调研 `resources/data/radaraddon/ai_vehicles/bundled.json`）；`TaovAiBridge.spawn`（子调研 `arena/TaovAiBridge.java:185`）；每次 TAOV 刷船占主线程 0.4–1.5 s（`docs/ai/tasks/2026-11-06-perf-ship-phys.md`）；战役 `live_limit` 默认 6、最大 24，失败退避 `min(2400, 100<<fails)` tick（子调研 `CampaignConfig.java:11,84`、`CampaignBodies.java:357`）。
- R6 召唤先例（本卡照抄其生成/预约/确认链）：`AirSupportOps.summonSortie` → `AirSupportSpawn.spawn(l, key, at, team, out)` → `SupportDrivers.reserve(driver, sid)` → `AirSupportHulls.add` → `IffRegistry.setTransient` ✓`R/radionet/AirSupportOps.java:99-140`；生成点地面上 `SPAWN_UP = 300` ✓`:47`；生成体积须全空气、±2 区块已加载（子调研 `AirSupportSpawn.java:33-49`）；等 TAOV 确认后才 `support`，最多 200 tick（子调研 `AirSupportOps.java:305-313`）。
- 对地支援驾驶：`GaDriver.support(l, sid, loadout, anchor)` 拒绝战役单位/池船/无 ai_flight ✓`R/ai/tac/GaDriver.java:206-215`；`GaSupport.anchor` 为 `final`（航母移动后对不上）✓`R/ai/tac/GaSupport.java:46`；**每 tick 把 AGM 补满** `p.agm.rounds = GaAgmStock.ROUNDS` ✓`:250`（与 BOUNDARIES"弹药以蓝图挂架为准"冲突）；支援机离场即删（子调研 `SupportOrbit.java:9-12`、`AirSupportOps.java:445-456` 调 purge）；生成 API 只给位置，航向用 `VsPhysics.teleportPose`、速度用 `applyDeltaV`；`GaSupport.kick` 只沿机头给 55 m/s（子调研 `GaSupport.java:437-445`）。
- 回池：`TaovAiBridge.release`（discard 回池）✓`R/arena/TaovAiBridge.java:603`；`purge`（删船）注释"战损船体回池后下一局会原船传送，表现为失控" ✓`:552-554`；discard 钩子 RETURN 调各驾驶员 `returnedToPool`、`GroundShipReset`、`MissileShipReset`、`VsPhysics.releaseHoldOnPool`（子调研 `mixin/taov/MixinAIPoolArenaKeep.java:39-76`）；`TacDriver`、`ShipDriver` 没有回池钩子（子调研）。
- 感知守卫：AI 读辐射源只走 `AiRwrSense`；`tools/ai/check_ai_sense_guard.py` 扫 `ai/ deadlystrike/ wingman/ carrier/ arena/ai`（子调研 `:19-25`）——新代码放 `ai/carrier/` 即在扫描内。
- 机库事实来源：仓库里**没有**"这艘航母载几架、什么型号"的实物来源（`carrier/` 是幽灵机、`HangarBlockEntity` 是羊毛计数且已停用，子调研）。
- 停服：`ShipDriver.onStop` 先交舵再清表；`AirSupportOps.stopped` 只清内存表，开服 `started` 再清并退款（子调研 `ShipDriver.java:336-353`、`AirSupportOps.java:417-438`）。

### TK-016 不变量（抄录，本卡适用）
8 按船号状态不得挂在可复用船号上（TAOV 池复用船号）——本卡所有按船号的表在回池 RETURN 与 `VsShipCache` 移除时清；15 施力只走 VsPhysics（`teleportPose`/`applyDeltaV`）；18 静态锁只有锁主能放；19 每船一个持杆者；20 开建与收货同一规则 + 退避；21 感知只走 `AiRwrSense`、武器以蓝图挂架为准。坑 9（TAOV 刷船贵、零速无转向权）、10（舵机转弯半径与航速无关）、11（物理预算）。

## 3 设计（定死）

### 3.1 新增 / 修改
| 类 | 改动 |
|---|---|
| `ai.carrier.CarrierGroup`（新，顶层） | 一个编队：组 UUID、维度、航母船号、护航船号（≤2）、打击点、机库计数 `hangar`、在空 `airborne`（船号 → 出动记录）、`lost`、`launched`、`recovered`、下次弹射 gameTime、退避次数 |
| `ai.carrier.CarrierGroups`（新，顶层） | 全部编队（内存，不存盘）；`onLevelTick` 每 20 tick 推进；`onStop` 清；**船号 → 组 的反查表**，在 `AIPool.discard` RETURN 钩子与 `VsShipCache` 移除时按船号清（新增调用点，见 3.5） |
| `ai.carrier.CarrierLaunch`（新，纯） | 弹射点/初速/航向计算：舰艏前方 60 m、甲板上方 40 m、航向 = 航母航向、初速 = 航母速度 + 55 m/s 沿航向；生成体积检查交给 `AirSupportSpawn.clear` |
| `ai.carrier.CarrierRecovery`（新，纯） | 进场点 = 舰尾后方 800 m、高 120 m（随航母移动每 tick 重算）；回收圈：距舰尾点 ≤ 250 m 且高度 ≤ 180 m 且相对航母速度 ≤ 70 m/s；回收窗口 = 有飞机处于返航段时 |
| `ai.carrier.CarrierLedger`（新，纯） | 守恒：`hangar + airborne + lost == initial` 每次变动后断言；违例记 ERROR 并冻结该组弹射 |
| `ai.carrier.CarrierCommands`（新，顶层） | `/radar_ai carrier spawn|status|clear`，权限 2 |
| `ai.ship.ShipPicture` / `ShipPlanner` | 新字段 `flightOps`（航向、航速）；`plan` 在撤退分支之后加"飞行作业"分支：`route=false`、给定航向航速、仍过导航安全护栏；不改 `ShipOrder` |
| `ai.ship.ShipDriver` | ① `fleets()`：组成员按 `CarrierGroups.zoneOf(sid)` 分组，旗舰 = 组指定航母（不是最小船号）；② tick 遍历：先走所有"指定旗舰"，再走其余（"旗舰先解"）；③ 新增 `returnedToPool(sid)` 清 `PILOTS/WORLD/DOWN/OFF` 中该船号（顺带修 TK-016 根因 7；由回池钩子调用）|
| `ai.tac.GaSupport` | ① 新构造参数 `refill`（默认 true 保持 R6 原行为；航母机传 false → 不补 AGM）；② `anchor` 改为可由提供者每 tick 更新（`Supplier<TacV>`，默认固定点保持原行为）；③ 返航改由 `CarrierRecovery` 给的移动进场点，不走 `SupportOrbit` 离场删船 |
| `mixin/taov/MixinAIPoolArenaKeep` RETURN | 增加调用 `CarrierGroups.returnedToPool(sid)`、`ShipDriver.returnedToPool(sid)` |

### 3.2 刷编队（命令，服务端主线程）
1. 命令点前方海面（`LoadedBlocks` 只读已加载区块，海面高度用 `SupportDrivers.groundAt`/海平面）选 3 个间隔 300 m 的点；区块未加载 → 拒。
2. `TaovAiBridge.spawn` 依次刷 3 艘 xgetl（**每 tick 至多 1 艘**，排队，避免一 tick 卡 3 s）；刷成登记进组；任一艘失败 → 已刷的回池、组作废、提示原因。
3. 三艘都被 TAOV 确认后（同 R6 等待规则，最多 200 tick/艘）交给 `ShipDriver`（无主人路径），zone = `cvbg:<组UUID>`。
4. 机库：`hangar = N`（命令给定，1–8）。**事实来源 = 命令里管理员声明的舰载机数与型号（jh17）**，每次出动从机库扣、回收加回、击落永久扣；本组内不再生（审卡要求"不凭空生成"：飞机数量有限且守恒；弹药 = 蓝图挂架、出动后不补）。

### 3.3 出动（每 20 tick 检查）
条件：组未冻结；`gameTime ≥ nextLaunch`；`airborne < 2`；`hangar > 0`；航母已加载且有驾驶；全服 TAOV 在空支援机未超 `AirSupportOps` 现有上限（复用其计数，不另立预算）。
1. `CarrierLaunch` 算弹射点；`AirSupportSpawn.clear` 失败 → 本次跳过（不扣机库），`nextLaunch += 100 tick`。
2. `AirSupportSpawn.spawn(l, "default:jh17", at, 航母阵营, out)`；失败 → 不扣机库，退避 `min(2400, 100<<fails)`（不变量 20）。
3. 成功 → `hangar--`、`airborne.put(sid, 记录)`、`launched++`、`CarrierLedger` 断言；`SupportDrivers.reserve`；IFF 同航母；`teleportPose`（航向）+ `applyDeltaV`（初速）；等确认后 `GaDriver.support(l, sid, loadout, 移动进场点提供者)`（`refill=false`）；200 tick 未确认 → 回池、`hangar++`、`airborne.remove`（不算损失）。
4. `nextLaunch = now + 1800`（90 s）。

### 3.4 回收
- 飞机打击结束（GaSupport 判 rtb 或弹药空或 120 s）→ 航线改为 `CarrierRecovery` 进场点（每 tick 随航母更新）；航母进入"飞行作业"：锁当前航向、航速 ≤ 10 m/s，直到在空飞机都回收或 90 s 超时。
- 进入回收圈 → 虚拟回收：未受损（质量 ≥ 出动时 95%）→ `TaovAiBridge.release`（回池）；受损 → `TaovAiBridge.purge`（删船，避开"战损回池原船传送"）；两者都 `airborne.remove`、`hangar++`、`recovered++`。
- 飞机被击落（船号从 VS 消失或 TAOV 判死，经 `VsShipCache` 移除/回池钩子得知）→ `airborne.remove`、`lost++`。
- 回池 RETURN 钩子收到组内在空船号但不是本组发起 → 按"损失"记（保守），ERROR 一行。

### 3.5 状态清理与停服
- 内存、不存盘：停服 `CarrierGroups.onStop`：在空飞机全部 `release` 回池、护航与航母交还 `ShipDriver`（其 `onStop` 已交舵）、清表；重启后编队不存在（§7）。
- 按船号的表（组反查、在空记录）在：回池 RETURN、`VsShipCache` 移除、组 `clear`、停服 四处清。
- 维度卸载：该维度的组按 `clear` 处理。

### 3.6 存档 / 网络 / 线程
- 存档：**无**（不新增 SavedData、不新增 NBT 键；编队不跨重启）。
- 网络：无新包；状态走命令输出。
- 线程：全部服务端主线程；施力只走 `VsPhysics`；不进物理线程。

### 3.7 明确不做
物理甲板起降、真实弹射器/拦阻索（P3-2）；航母专用蓝图与舰载机库实物方块（P3-2，需美术与用户定）；编队跨重启；战役接入（刷在战役节点、受战役 live_limit 管）；护航按扇区防空分工（P3-2，首版护航沿用现有自动交战）；玩家舰入编。

## 4 验收（不许删改；要改先在卡上申请）
离线（`tools/ai/test_cvbg_p3_1.py`，javac 编译真实生产纯类 + 替身）：
1. `CarrierLaunch`：航母航向 0°/90°/任意、航速 0/10 m/s → 弹射点在舰艏前 60 m、甲板上 40 m ±1e-9；初速 = 航母速度 + 55 m/s 沿航向。
2. `CarrierRecovery`：进场点随航母移动；回收圈三条件逐一单独不满足 → 不回收；全满足 → 回收。
3. `CarrierLedger`：随机 1000 步（出动/回收/击落/确认超时/回池异常）序列后 `hangar + airborne + lost == initial` 恒成立；`hangar` 永不为负；hangar = 0 时不出动；airborne = 2 时不出动。
4. 退避：连续 3 次刷机失败 → 下次时间按 100、200、400 tick 递增且机库不扣。
5. `ShipDriver` 旗舰：组内航母船号大于护航船号时，`fleets()` 仍以航母为旗舰；遍历顺序航母先于护航（替身 PILOTS）。
6. `GaSupport`：`refill=false` 时 AGM 不回满（`refill=true` 保持原行为——R6 回归）；移动锚点每 tick 取提供者的值。
7. 回池清理：组内船号经 RETURN 钩子后，`CarrierGroups` 反查表、`ShipDriver.PILOTS/DOWN/OFF` 中无该船号。
8. **变异**：去掉 `airborne < 2` 判定、去掉"刷机失败不扣机库"、旗舰仍取最小船号、`refill` 忽略、RETURN 不清反查表——每个都须让上面至少一项失败（贴输出）。
9. 感知守卫：`python tools/ai/check_ai_sense_guard.py` 通过（新代码在 `ai/carrier/`）。
10. 类型检查：不涉及 TAOV 的新增/修改文件在 mapped 类路径下 0 错；涉及 TAOV 的文件替身编译通过并写明。

游戏内（运行待验，交整合卡清单）：
11. `spawn 4 <点>`：30 分钟内出动 ≥ 6 次；`status` 守恒式成立；无"建好就删"循环（日志无同一组反复刷船）；在空同时 ≤ 2。
12. 编队：护航在阵位跟随航母；航母不是最小船号时编队仍以航母为首。
13. 回收窗口内航母航向变化 ≤ 5°；窗口结束后恢复巡逻。
14. `clear` 与停服：在空飞机回池、编队交还；重启后无残留驾驶（`/radar_ai ship list` 无该组船）、无静态锁残留。
15. 回池后同船号被 TAOV 发给其他 AI：新 AI 不继承本组任何状态（不被当舰载机、`ShipDriver` 不再记 DOWN/OFF）。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 类型检查（命令 + 输出）；替身编译文件清单
- [ ] 离线测试通过数；变异输出
- [ ] 感知守卫通过
- [ ] 无吞异常；静态表四处清理
- [ ] 协议 / 存档键 / 注册 ID：未改
- [ ] 与整合线冲突文件

## 6 结果（执行者填）

## 7 风险与未知
- xgetl 代用航母：没有甲板、外形不是航母，只验证编队与出动/回收逻辑；航母蓝图与机库实物方块待 P3-2 由用户定。
- 机库事实来源 = 管理员命令声明的数量，组内守恒、不再生；是否满足"不凭空生成"的口径请审查判断（另一做法是扫航母船体上的实物机体，见 `WingmanDeckScan`，可行性未核实）。
- 编队不跨重启：停服时在空飞机回池；TAOV 开服是否重置池、`GaDriver.enrol` 会否接管遗留机未核实（子调研）。
- `GaSupport` 是 R6 与本卡共用的类：改动须保证 R6 行为不变（验收 6 回归）。
- 物理预算：3 艘船 + 2 架机；每次刷机 0.4–1.5 s 主线程，出动间隔 90 s 下平均可接受，需实机 spark 对照。
- TAOV 飞控零速无转向权：初速给到舰速 + 55 m/s 规避；仍可能在刷出后首秒失速（实机看）。

## 8 审查结论
### 8.1 Fable 审卡
- 会话 `session_01AcTM7S1YKsvJ42oTXvuAzd`；配置/实际服务模型均为 `claude-fable-5-2`；审的是 `fac3b471`。**结论：驳回，返修后复审一次。**
- 阻断：B1 用户拍板引用在本分支不可见（本分支基线早于 PL-017 §7.2 记录提交 → 已 cherry-pick `3dbed273`）；B2 回收圈（≤250 m、≤180 m）用现有 `GaPlanner` 绕锚 700–800 m、250–500 m AGL 的盘旋到不了，"GaSupport 判 rtb"在源码里不存在（`rtb()` 只由电台按油量调），打击点也从未下发（`supportStrike` 未提）；B3 确认超时/接管被拒不计失败不退避 → 建好就删循环；B4 阵营/IFF/目标策略未定义：非战役船 `legal*` 恒假 → 护航永不交战，`AirSupportSpawn.spawn` 默认 friendly/hired，`AirSupportHulls` 会被玩家近防当自己的飞机。
- 高：H1 机库来源偏离 PL-017 §6.0（须用户明示）、"弹药按蓝图不补"不实（GA 虚拟弹：火箭/机炮不限、AGM 每 20 s 补 1）；H2"复用 AirSupportOps 全服上限"不存在，组数无上限；H3 航母/护航自身消失、TAOV 默认回收规则未取证；H4 崩溃后遗留 TAOV 船会被 `GaDriver.enrol` 接走；H5 `ShipDriver` 改动夹带回池清理且清不全、遍历顺序改动波及战役舰队；H6 初速被 `GaSupport.kick` 覆盖、刷出当 tick 船对象可能未就绪、40 m 高度易坠海。
- 中/低：M1 账本重入重复计数；M2 Mixin 须反射且单独 try、`release` 降级不触发 RETURN；M3 改动表缺包内可见性、`VsShipCache` 无按船回调、`GaSupport` 四处构造点；M4 `GaSupport` 共用类回归；M5 受损判定须用 `inertiaMass`、`purge` 开销；M6 锁直航与导航护栏冲突、超时后重入；M7 物理预算写成定论；M8 切片过大（建议拆 P3-1a 编队+旗舰、P3-1b 出动/回收、回池清理小卡）；L1–L6（退避公式、`isLiveMinecraftLevel`、命令类重名、可证伪验收、替身说明、偏离声明）。
- 处理：B1 已补；其余待用户裁定 H1（机库来源/弹药口径）、H2（预算与 `live_limit` 关系）、B4（编队阵营）后，按 M8 拆卡重写并送同一会话复审。
### 8.2 Fable 审代码
（待填）
