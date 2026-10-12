> 历史模块设计参考：以下“当前协议”“本轮”“已落地/预留”为记录时状态，不是实时事实或自动并行授权。执行规则以根 AGENTS.md 为准，版本从源码读取。

# 致命打击 Deadly Strike — 三路并行约定

主题更新：**致命打击 / Deadly Strike**。  
把雷达模组导弹接到 TAOV **AI 船 / AI 飞机**的自主作战上，并让玩家能高度自定义 AI；另做一个 VS 船「手办」缩小方块。

当前协议仍 **352**。GUI / 手办若加包再 bump，**不要抢 id**。

权威环境：`AGENTS_DEV_ENV.md`。重叠文件仍按 `AGENTS_HANDOFF.md`。

---

## 三路分工（先读再改）

| 路 | 负责 | 主要目录 / 入口 |
|----|------|-----------------|
| **A 导弹核（本会话）** | AI 船/机**真正打出挂架与弹道导弹**；索敌、冷却、难度策略、给 GUI/编程用的底层 API | `com.yourname.radaraddon.deadlystrike`，入口 `DsHooks` / `DsFireGate` / `DsShipBrain` |
| **B GUI 面板** | 玩家调控 AI 船**难度、武备开关、射程/齐射**；面板读写 `DsEngagePolicy` | 新 Screen / Menu / 包。**不要**重写发射。协议 bump 时在本文件登记包名 |
| **C 可视化编程 + 手办** | 模块化作战逻辑图 → 实现 `DsProgram`；VS 船缩成 **1 方块 = 1px** 的手办方块 | 编程只调 `DsHooks.setProgram`；手办**不要**碰 `FullShipIO.deployKeepItems` / `VS2ShipOps` / 蓝图出入库，除非看板同意 |

禁止互相覆盖：`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`RadarAddonNetwork`（A 路本轮**不改网络包**）、`LaserPodRackScan`、`NukeSpectacleRenderer`。

织进 TAOV 的 mixin **禁止硬引用** `deadlystrike` 类（CNF），要调就 ClassLoader 反射。

---

## A 路已经落地的核（给 B/C 用）

包名：`com.yourname.radaraddon.deadlystrike`

| 类 | 作用 |
|----|------|
| `DsHooks` | **给另外两路的唯一门面**：读/写策略、挂程序、扫武备、手动请求发射 |
| `DsEngagePolicy` | 难度 1–5 + 武备开关 + 锁时/冷却/齐射/射程。可 `save`/`load` NBT |
| `DsProgram` / `DsIntent` / `DsIntentKind` | 编程图输出意图：`HOLD` / `ENGAGE` / `DEFEND` / `RTB`。默认 `DsEngageNearestProgram` |
| `DsWorldView` | 编程节点只读快照（船 id、位置、目标、槽位数） |
| `DsLoadout` / `DsWeaponSlot` / `DsWeaponChannel` | 船上真实武器：`RACK`（挂架） / `ORDINANCE`（弹道药心） |
| `DsFireGate` | 统一开火：`OrdinanceLaunch.tryFire(..., plan)` 或 `ContraptionRackAccess.tryFire`；ThreadLocal `DsLaunchContext` 给新弹打上 `ai_controlled` + `ai_target_ship` |
| `DsShipBrain` | 服务端 tick：TAOV AI 船，或 `DsHooks` 里登记了策略/程序的玩家船 |
| `DsPolicyStore` | 按 `shipId` 记策略和程序（内存；持久化由 GUI 方块 NBT 负责） |

**飞机**：`FighterAirPilot.launch` / `BvrAirPilot.fireShot` 先尝试真实挂架，失败再走原来的凭空出膛（保留旧 AI 弹种行为）。无脑方块的 TAOV 飞机走 `BvrAirGhost`，舰脑会跳过。

**船**：不再只靠 `AIMissileBlockEntity` 凭空刷弹。有药心/挂架就打真弹。`ai_missile` 方块仍可自己 tick，脑不重复打它。挂架开火走 `LaserPodRackScan.fire`（世界格）或 `ContraptionRackAccess.tryFire`（组装件）。

有 `FighterAirBrain` / `BvrAirBrain` / TAOV `ai_air` 的船不走舰脑齐射，避免和空战脑抢弹。

---

## B 路（GUI）已落地

- 方块 `radaraddon:ds_console`（致命打击指挥台）。放在船上右键打开。
- 读写仍走 `DsHooks.policyOf` / `setPolicy`。武备列表只走 `DsHooks.loadout`，不扫船、不 `getBlockEntity`。
- 面板：难度 1–5（`fromDifficulty`）以及锁定 / 冷却 / 齐射 / 近远界 / AAM / SAM / AGM / 挂架 / 药心 / 机头。
- 包在独立通道 `radaraddon:ds_policy`：`DsPolicySyncPacket`、`DsPolicySavePacket`。**没改** `RadarAddonNetwork`，主协议仍 **352**，不抢主通道 id。
- 顶层类：`DsConsoleBlock`、`DsConsoleBlockEntity`、`DsConsoleScreen`。无内部 record。

---

## C 路预留

### 可视化编程（已落地）

- `DsGraphProgram` 实现 `DsProgram`。节点：起点、有目标、有挂架、有药心、交战、防御、待命、返航。
- `tick` 只返回 `HOLD` / `ENGAGE` / `DEFEND` / `RTB`，不发射。
- 指挥台「程序」页编辑；写入后 `DsHooks.setProgram`。空程序或「最近目标」不挂自定义图，核仍用 `DsEngageNearestProgram`。
- 手办（1 方块 = 1px）本轮没做。

### 手办模型方块（1 方块 → 1px）

- 新方块 + 烘焙网格，不要改蓝图出入库主路径。
- VS 船体素读只读快照；不要对未加载 chunk 狂 `getBlockEntity`。
- 渲染用自有 buffer，不要全局 `Tesselator.getInstance()`。
- 建议包名：`DsFigurineBakePacket`（若要同步网格再 bump）。

---

## 验收（导弹核）

1. TAOV AI 水面舰：船上有弹道药心或挂架时，交战会消耗真弹而不是只刷 `agm_2tanshe`。
2. TAOV AI 飞机：有远/近距挂架时优先打挂架，没有才凭空出膛。
3. 难度策略能拦住齐射间隔；友军 IFF 仍走 `AiMissileTargeting`。
4. 玩家船默认**不会**被舰脑接管，除非 GUI/编程 `setPolicy`/`setProgram`。

---

## 本路不碰

蓝图预览 tint、`FullShipIO.deployKeepItems`、`VS2ShipOps`、CBC/TAOV 炮弹 pin、协议 352 包形状。
