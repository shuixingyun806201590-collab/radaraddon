# FCR-W1 火控武器栏：舰队目录新弹各自独立种类 + 重型舰空（SM-6）专属面板

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户需求（2026-10-26 原话见第 1 段），用户已拍板「新武器全部单列」+ 重型舰空面板四项
- 执行：Claude Opus 5.5（本会话）；允许替代：无
- 准入：推送 GitHub、javac；本环境无 `libs/` 与 Gradle 缓存，不能 `reobfJar`
- 审查：Claude Fable 5.1 / 高（非执行会话）
- 基线：`integrate-20261014@5aea2d02` ｜ 分支名：`feat/fcr-weapon-split`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 构建部署
- 相关技术卡：已查 `工作经验/tech/INDEX.md`，无直接命中；经验 [网络容量](../../../工作经验/lessons/network-capacity.md)、[运行边界](../../../工作经验/lessons/runtime-boundaries.md)
- 不许碰：Registry ID、NBT/SavedData 键、面包原武器 kind 0–48 的语义、制导律

## 1 目标与玩家可见结果
用户原话：“机载雷达（包括机载火控雷达）和火控雷达的武器栏位 我们新的武器和之前的面包军火库的武器UI是共用的需要细化 比如说现在重型舰空和垂发防空是绑在一起的 需单独给重型舰载对空导弹分出来和给一个他自己的ui”。

进游戏：舰载火控 / 机载火控武器栏里 SM-6、ESSM、S-400 三型、爱国者两型、AIM-54/AIM-260/R-37M、LD-10/Kh-58/Kh-31P、Harpoon/Kh-35U/Kh-32/Oniks/Termit 各占一行，用自己的名称；选中后态势图画它自己的最大射程（绿）与最小安全距（黄）圈。选中 SM-6 时 OPTIC 位（舰载）/ STRIKE 位（机载）换成 SM-6 面板：名称射程、8 单元剩弹与正在发射的单元、出筒进度、中/末制导、是否需照射/锁定/在飞弹数、对锁定目标的拦截时间与包线判定。面包原武器不变。

## 2 已证事实（基线 5aea2d02）
- `fleet/FleetRound.java:52` `rackKind()` 把新弹映射到面包旧码：sam()（S-400/PAC）→12，antiRadiation→15，airToAir→17，**SM-6/ESSM/全部反舰→5（巡航导弹）**。
- `LaserPodRackScan.java:675-677` classify 直接用 `rackKind()`；`TrackingRadarScreen.onWeaponList` 以 `kind+call` 分组 → S-400/PAC 与面包「垂发防空弹」合成一行，SM-6 与反舰弹合成「巡航导弹」一行（用户看到的“绑在一起”）。
- 判定散落在各处按数字比较：FCR 发射 `FcrWeaponActionPacket`（isArm=15、14/17 远距主动、射程/安全距表）、机载发射 `AirborneRackFirePacket`、`DsWeaponSlot`（AI 武器分类）、`AcmKinds.ofRack`、`MunitionLoadHud.fireReady`（12 看油量字节）、`AirbornePylonSnap` AAM 家族、`RackTune`、`MunitionRackArmInteractionPointType`、HUD 颜色/图标/档位。
- 已占用编号：rack kind 0–48；`DsWeaponSlot` 50/51/52（鱼雷/布雷轨/烟幕）。
- 发射实际只走 `FleetLauncherBlockEntity.request`（`RackMunitionLaunch.spawn` / `ContraptionRackAccess.fireHitNow` 对 FleetLauncherBlock 先返回），与 kind 无关；kind 只决定门限、锁定要求、AI 分类、显示。
- SM-6 开盖 30 tick 后才出弹，旧 FCR 路径当场 `tagNearby` 找弹 → 找不到或错绑别的弹；S-400/PAC 走 `SamRadarScope/SamRadarLink` 精确交接。

## 3 设计（已实现）
- 新顶层纯 Java 类 `fleet/FleetRackKinds`：18 个新码 60–77（只追加），每码 roundId、名称、HUD 短标、射程（=FleetRound.range）、最小安全距、速度、中/末制导、`needsIllumination`（本游戏发射即绑定目标，全为否）、`base()` 回旧码；`etaSec`/`envelope` 与 FCR 发射门限同一公式。
- `FleetRound.rackKind()` 返回自有码，原表达式保留为 `legacyRackKind()`；不变量：`base(rackKind()) == legacyRackKind()`。
- 所有行为判定先 `base()`：LaserPodRackScan 18 个 is*Kind + supportsOpticalMode、`isFleetRadarRound`、MunitionLoadHud.fireReady、DsWeaponSlot 全部分类、AcmKinds.ofRack、FCR/机载发射的 ARM/远距 AAM、RackTune、机械臂交互点、HUD 颜色、SeekerArchetype（舰队 SAM 标“远距主动”，不再标“对舰巡航”）。名称、射程圈、图标、HUD 标签按自有码。
- 新顶层 `fleet/FleetCellState`（单元数/掩码/发射中单元/出筒%/在飞数）+ `network/FleetCellWire`；`FcrWeaponListEntry`、`AirbornePylonSnap` 末尾追加该字段；非舰队行只多 1 字节。
- `FleetLauncherBlockEntity.cellState()`；`MunitionLoad.fleetAt()`；`FcrStrikeTracker.inFlight(rack)`。
- `FleetLauncherKind.exactHandoff()` = sam() || SM-6：SM-6 延迟出筒改走 SamRadarLink 精确交接（不再近旁搜弹），SamRadarLink 的 TOI/安全距用 FleetRackKinds。
- 面板：`fleet/HeavySamReadout`（纯文本逻辑）+ `client/screen/HeavySamPanel`（绘制、射程圈）；TrackingRadarScreen 选中 SM-6 占 OPTIC 位、选中任一舰队弹画双圈；AirborneFcrScreen 选中 SM-6 占 STRIKE 位、B 显画射程线；HudRadarScope 舰队 AAM 用自有射程。
- 协议：主通道 364→365（kind 语义 + 两处新字段）；主通道包数 251 不变；EO 8 / fleet 15 未动（其包不带 rack kind）。
- 明确不做：Spike(33)/Mk62(1) 仍用旧码（不在用户列表、走光电/布雷专用路径）；面包原武器、存档键、制导律不改。

## 4 验收（不许删改）
1. 新码 60–77 唯一、不撞 0–48 与 50–52 → `test_fcr_weapon_split.py` probe「code …」。
2. 每个 FleetRound：`base(自有码)==legacyRackKind()`，18 弹拆出，其余 5 弹保持旧码 → probe「base(own kind) == legacy kind」。
3. 所有 rack-kind 谓词、DS AI 分类、ACM、fireReady 对新码与旧码结果相同（不能因拆码而发不出去）→ probe「P(k) == P(base k)」逐码逐谓词。
4. 自有名称/射程/安全距/短标，18 名互不相同，射程速度与 FleetRound 一致 → probe + 源码对表。
5. 面板四项：名称射程、单元/发射中/出筒%、制导与照射/锁定/在飞、拦截时间与包线（与 FCR preMiss/TOI 同式）→ probe「panel …」「envelope matches FCR preMiss」「eta matches FCR launch TOI」。
6. 线格式往返、非舰队行 1 字节、16 单元掩码 → probe「wire round trip」。
7. 协议 365、包数 251 → 契约。
8. 回归测试在旧代码上失败：`python tools/ai/test_fcr_weapon_split.py --old` 对 5aea2d02 FAIL。
9. 全量 `tools/ai/test_*.py` 与基线对比无新增失败。
- 游戏内检查项（交整合卡）：① 同船放面包垂发防空弹 + S-400 + SM-6 + Harpoon，舰载火控武器栏四行各自名称；② 选 SM-6：面板 8 格、发射一发看到对应格变黄 + 出筒% + 在飞 1，锁定目标显示 T≈ 与包线内/超射程；③ 态势图绿/黄双圈随选中武器变化；④ 各新弹仍能在火控发射、ARM 无锁发射、AIM-54 远距主动；⑤ DS AI 船仍会用 S-400/AIM-54/Kh-58；⑥ 机载火控 STORES 选 SM-6 显示面板，B 显有射程线；⑦ 双端同 jar 全退再进（协议 365）。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [ ] 编译通过：**编译待验**（本环境无 `libs/`、无 Gradle 缓存，`reobfJar --offline` 不可跑）；已做 javac 解析（29 个改动/新增 Java 文件 0 语法错误）与纯类 javac 编译
- [x] 相关测试全跑（第 6 段）
- [x] 回归测试在旧代码上失败（第 6 段）
- [x] 无吞异常；新增静态状态：无（FcrStrikeTracker 只读已有 PENDING）
- [x] 协议：主通道 364→365；存档键 / 注册 ID：未改
- [x] 与整合线冲突文件：见第 6 段
- [x] 无违反不变量（顶层类：FleetRackKinds/FleetCellState/FleetCellWire/HeavySamReadout/HeavySamPanel 均顶层）

## 6 结果（执行者填）
- 做了：第 3 段全部。改动已有测试 3 处钉死旧文本的断言（`test_new_fleet_weapons`/`test_heavy_bombs_hud` 协议号改为 ≥364；`test_pod_gps_frame` 由 `rackKind() == 5` 改为等价的 `FleetRackKinds.isFleetRadarKind(...)`，语义由新测试证明）。
- 测试：`test_fcr_weapon_split.py` 93 项（probe 668 断言）全过；`--old` 5aea2d02：24 过 48 败（预期失败）。变异：去掉 isArmKind 的 base() → 4 条失败。全量结果见下。
- 首轮全量发现 9 个回归（ACM 测试单独编译 AcmKinds、fleet_flight 单独编译 FleetRound、launcher_entity_mismatch 钉 samAt 原文）：AcmKinds 保持纯类、改在 AcmRacks 归一；samAt 恢复原文；fleet_flight 编译清单加 FleetRackKinds。
- 全量：基线 5aea2d02 231 个 156 过；本分支 232 个 157 过，失败集合与基线完全相同（75 个均为基线既有失败，多为缺 MC/外部依赖）。
- 提交：`5e286522`（实现）、`a1800ee5`（回归修复）；integrate-20261014 无新提交，无需合并，快进推送。
- 编译：编译待验；运行：游戏待验（第 4 段游戏内检查项）。

## 7 风险与未知
- 外部 CC 脚本（`compat/cc/WsoQuery`）若按 kind 数字判断舰队弹，会看到 60–77。
- 旧 S-400/PAC 在 HUD 档位改为“待发管”显示（原显示假的“油量”），属显示变化。
- 最小安全距是游戏平衡值（只影响 FCR 报告与面板包线），未实测出筒距离；需实机按 SM-6 出筒高度校正。
- SM-6 改精确交接后，FCR 的 TOI 播报从开火时改为出筒时（晚 1.5 s）。

## 8 审查结论（审查者填）
