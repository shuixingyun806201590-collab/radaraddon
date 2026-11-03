# PL-010 活动载具：OP 采集 VS 载具 → 绑定玩家 → 区内召唤 → 阵亡删残骸 + 冷却

- 类型：新点子评估（用户已定方向，默认细节待确认）
- 策划/执行：Claude Opus 5.5（执行会话 session_01AcTM7N1YiPL5HpukkYBz63）｜拍板：用户｜复核：A 档（复制/存档）由整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 安排
- 基线：`integrate-20261014@a46db9fa`｜分支：`feat/event-vehicles`（只推分支，不合整合线、不开 PR、不部署、不跑 reobfJar）
- 状态：已出方案（默认值先实现，第 7 段待用户确认）

## 1 问题
做一个"搞活动"功能：OP 在 `/vsphys gui` 里管理活动载具库，把载具绑定给玩家；玩家在指定区域召唤；PVP 阵亡后旧车残骸删除、冷却后可再召唤。要防复制，不能伤存档和网络。

## 2 输入
- 用户原话要点（经整合会话转述，2026-11-03）：总开关在 vsphys GUI 且可开关"非 OP 是否可用"；PVP 阵亡复活后重新给 VS 载具、原残骸删掉、OP 可调复活时间；OP 准星对着 VS 实体时荧光包线 + 提示快捷键（开关开启前提）以"VMOD 上传服务器蓝图"的方式保存；OP 在 GUI 里把载具绑定给玩家名；玩家在 OP 设的两个 5×5 区块固定区之一，或以某 VS 实体（如航母）为中心的 5×5 区块范围内/其上，把载具召唤到面前；GUI/按钮遵循 vsphys 风格。
- 源码事实（文件:行号，基线 a46db9fa）：
  - vsphys GUI：`client/screen/PhysDiagScreen.java:145-172` 页签行（`RadarGuiTheme.SelectableButton`，最后一个"知识"到 left+280，"刷新"在 left+W-72）；打开/动作须 `hasPermissions(3)`（`network/PhysDiagActionPacket.java:71`）。
  - 完整存船：`shipyard/FullShipIO.snapshotKeepItems`（不吃世界、含 VMod vEntity 图 `BlueprintVModGraph.captureVEntities`、SchemCompat、ControlCraft 附属船、TAOV 注册表、CBC 拆回）；`captureKeepItems`/`snapshotKeepItems` 开头已有战役单位拒绝（`FullShipIO.java:43,54`），是所有入库/回收/导出/工坊/排障捕获的唯一入口（调用点：ShipYardOps 674/1312/1378、AircraftBayBlockEntity 200、BlueprintImportOps 68/92/138、DsLibraryOps 328、PhysAutoRemediation 261、ActivityOps 583）。
  - 剥货：`BlueprintImportScan.sanitize`（深拷贝 + `BlueprintInventoryStrip.stripInPlace` + 去 TAOV 注册数据），设计局放出就是 `sanitize → FullShipIO.deployKeepItems`（`DesignBureauOps.java:503-508`）。
  - 删船：`VS2ShipOps.deleteShipConfirmed`（含 EW-06 保险钩子 `InsuranceHooks.onModDeleted`）；删后掉落清理 `AiDiscardDropCleanup.snapshotItems/scheduleDelayed`。
  - 保险：保单只挂在库记录（storageId）上（`InsuranceHooks.retrieved/stored`）；活动实例不能入库 ⇒ 不可能有保单线。
  - 独立通道样板：`bombsight/net/NordenNetwork`（`radaraddon:bombsight`），注册在 `RadarAddonMod.java:2056` 附近。主通道 374 不加包。
  - 世界线框样板：`client/BlueprintReviewWorldRenderer`（自有 `BufferBuilder`、AFTER_TRANSLUCENT_BLOCKS、船坞盒八角转世界）；射线挑船 `client/BlueprintReviewHud.pickTarget`。
  - 名称冲突：已有 `activity/` 包 = "活动维"（独立维度），与本功能无关。本功能包名用 `eventveh`，存档键用 `radaraddon_event_vehicles`。
- 技术卡索引：已查。命中 [EW-06 保险复制](../tasks/2026-10-15-ew06-insurance-dupe.md)（不变量：删船钩子只在 `VS2ShipOps.deleteShip` 一处；保单只跟库记录走）；`工作经验/lessons/network-capacity.md`（主通道满额，新功能走独立版本通道、解码有上限）；`runtime-boundaries.md`（顶层类、FakeLevel、自有 buffer）。TK 表无"活动/召唤/复制"专卡；无效试法：无。
- BACKLOG：无相关行。

## 3 现状判断
- 现有船坞是"玩家自己的船进出库"，没有"OP 发车、玩家限区召唤、死亡回收"的活动玩法；arena 是对战房间（专用维、一次性出生、阵亡不可重生），不能直接复用其流程，但其"删船后清掉落"思路可复用。
- 最大风险是复制：活动车刷出来是免费的，任何能把它变成物品/库记录/蓝图的路径都会变成刷物品/刷船。

## 4 方案
**A（推荐，已实现骨架）：服务端蓝图文件库 + 独立 SavedData + 独立通道。**
玩家感受：OP 准星对船出现荧光框，按 F7 存入活动库；GUI"活动"页列出库、绑定玩家、设区；玩家按 F6 打开召唤面板，在区内点"召唤"，车出现在面前；阵亡后旧车消失，冷却完再召唤。
对标：战雷"重生点选载具"、DCS 多人"机位 + 冷却"。
模块：新包 `eventveh/`、`client/eventveh/`；只给 `FullShipIO` 两个捕获入口加一行拒绝、`PhysDiagScreen` 加一个页签按钮、`RadarAddonMod` 注册一行。不碰既有存档键/Registry/主通道/VS 物理（只读 `VsPhysics` 查船与坐标变换）。成本：中（3 阶段，A 档复核）。
风险：VMOD 约束重连、Create 结构在召唤时的行为与船坞出库同风险（同一 `deployKeepItems` 路径）。

**B：直接调 VMOD 自己的服务器蓝图（.vschem）接口。**
VMOD 的蓝图流程是"服务端序列化 → 分包发给客户端存本地 → 粘贴时再从客户端上传"，没有服务端常驻库；接口在内部类里，本容器无 the_vmod jar 无法核对签名，版本一变就断；且整包往返客户端正撞 2 MB NBT 包上限。成本：大，风险高。

**VMOD 调研结论**：选 A。`FullShipIO.snapshotKeepItems` 已在服务端完成 VMOD 所做的事（VEntityManager 约束图 + SchemCompat onCopy/onPaste），蓝图只落服务器文件、不经客户端，等价于"上传服务器蓝图"且无包大小问题。待 Grok 有 jar 时 `javap` 核对 `net.spaceeye.vmod.schematic.*` 是否存在服务端 API，若有且用户坚持，再做 .vschem 导入为 B 的增量（不替换 A）。

## 5 推荐
A。默认值（全部可在 GUI 改，存 SavedData `radaraddon_event_vehicles`）：
1. 活动总开关：关；非 OP 可用：关；OP 采集模式：开；冷却：30 s（0–600）；阵亡计数：只算被玩家击杀（可改"任何死亡"）；刷出保留容器物品：关（默认剥空）。OP 判定 = 权限 3（与 vsphys GUI 一致）。
2. 采集：只 OP、准星射线命中（客户端选目标，服务端用 `VsPhysics.rayShips` 复核同维、≤160 格）→ `snapshotKeepItems`（不改原船）→ 压缩 NBT 写 `<world>/radaraddon/event_vehicles/<uuid>.nbt`，单文件上限 16 MiB、库上限 64 辆；不放物品 NBT、不发客户端（GUI 只收名字/方块数/尺寸）。拒绝采集活动实例本身、战役单位（沿用 FullShipIO 拒绝）。
3. 库/绑定：改名（≤32 字）、删除（文件同删，在场实例照旧按规则清）、绑定/解绑玩家名（每辆 ≤16 人；一人可绑多辆；同一时刻每人只有 1 辆在场）。
4. 召唤区：固定区 2 个（OP 站位所在区块为中心 5×5 区块，记维度）+ 锚定船 1 个（准星船，船本地坐标下以船坞盒中心为心 ±40 格见方，竖直从船底 −8 到船顶 +96，随船平移旋转）。玩家在任一区内才可召唤。刷在玩家面前 6 格、离地按蓝图高度抬升；先空位检查（方块非空气/可替换、与其他船世界盒相交、盒内有其他玩家）任一不过就拒绝并说原因。
5. 阵亡：活动开启且玩家有在场实例 → 删实例（不掉落）、开始冷却；不自动刷出。主动召唤新车时旧实例先删。
6. 防复制：在场实例 id 入服务端索引；`FullShipIO` 两个捕获入口对其一律返回 null（⇒ 入库、回收、排障回收、蓝图导出/导入、工坊入库、DS 库全拒绝；保单因入不了库而不可能挂上）；拆活动实例方块不掉落（BreakEvent 取消后直接置空气）；删实例前后 `AiDiscardDropCleanup` 清新掉落；刷出前 `BlueprintImportScan.sanitize` 剥空。所有请求服务端复核：OP 权限、开关、绑定、区域、冷却、速率（每人 1 次/秒）。
7. 网络：新通道 `radaraddon:event` 协议 1：0 C2S 动作包、1 S2C 状态包。字符串/列表都有上限，解码越界直接抛弃。
8. 持久化：新 SavedData，不改旧格式；重启后设置/库索引/绑定/区/冷却/在场实例 id 保留，服务器启动后与每 10 s 清理已不存在的实例。

## 6 拆卡草稿
- E1 服务端核心｜SavedData+文件库+绑定+区+召唤+阵亡+防复制钩子+权限+通道｜Opus 5.5 执行 / A 档复核｜先
- E2 客户端｜vsphys"活动"页签 → 活动界面（vsphys 同款框/按钮）、准星荧光框 + F7、F6 召唤面板｜同上｜依赖 E1
- E3 任务卡+经验+离线测试 `tools/ai/test_event_vehicles.py`｜同上｜依赖 E1/E2
- E4（待用户）Grok 4.6 编译 + 独立测试实例实机验（不碰三包）

### UI 规格（ui-card 要点）
- 入口：vsphys 页签行末尾加"活动"（SelectableButton 34×16，left+284），点击打开活动界面；活动界面左上"返回"回到 vsphys（保留原状态）。
- 活动界面 420×268，同 vsphys 底板/标题栏配色（`RadarGuiTheme` 面板、`SelectableButton` 选中态、`PrimaryButton` 主操作、`StyledButton` 次操作）。
- 页签：库（列表 + 改名框 + 删除二次确认）、绑定（选中载具 + 玩家名输入 + 绑定/解绑 + 已绑列表）、区域（固定区 1/2：设为我所在区块/清除；锚船：设为准星目标/清除；显示中心与维度）、设置（总开关、非 OP 可用、采集模式、阵亡计数、保留物品、冷却 −/+ 10 s）。
- 玩家召唤面板（F6，非 OP 在"非 OP 可用"开启时可开）：我的载具列表、状态行（在区内/冷却剩余/在场）、"召唤"主按钮、"收回"按钮。
- HUD：OP + 采集模式 + 总开关开时，准星船画荧光青绿脉动线框（自有 buffer），屏幕下方提示"[F7] 保存为活动载具：<船名>"。键位可在控制设置改。

## 7 拍板（待用户确认）
1. 阵亡后是否**自动**在复活点给车？默认否（冷却完到区内手动召唤）。
2. 只算 PVP 击杀还是任何死亡？默认只算被玩家击杀。
3. OP 权限级别 3（与 vsphys 一致）还是 2？
4. 锚定区竖直范围（默认船底 −8 至船顶 +96）与"其上"含义是否够用。
5. 刷出是否剥空容器/弹药（默认剥空，可在设置里开"保留"——开了等于免费发弹药）。
6. 库单文件 16 MiB / 64 辆上限是否可接受（这是活动库存储上限，不是玩家船尺寸上限）。
7. 活动实例是否计入玩家船坞绑定名额/世界归属（默认不计入、不写 worldClaims；影响依赖归属的功能如 myship）。
8. 是否需要 .vschem 导入（方案 B 增量）。
9. 默认键位 F7 采集、F6 召唤面板是否合适。

## 8 回顾
实测后补。
