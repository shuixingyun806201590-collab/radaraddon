# EV-1 活动载具：OP 采集 VS 载具 → 绑定玩家 → 区内召唤 → 阵亡删残骸 + 冷却

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（E0–E3 已推分支；编译与实机待 Grok 4.6）
- 来源：策划卡 [PL-010](../plans/PL-010-event-vehicles-20261103.md)（默认值先实现，第 7 段待用户确认）
- 执行：Claude Opus 5.5 / 高（会话 session_01AcTM7N1YiPL5HpukkYBz63）；允许替代：无
- 准入：能推 GitHub；本容器无游戏库，**compileJava / reobfJar / 进游戏由 Grok 4.6 补**
- 审查：A 档（Claude Fable 5.1 / 最高，复制/存档/协议），由整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 安排；不是执行会话
- 基线：`integrate-20261014@a46db9fa`｜分支：`feat/event-vehicles`（E0 878d53e0、E1 0a561426、E2 349994c4、E3 本卡提交）
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 相关技术卡：[TK-011](../../../工作经验/tech/TK-011-event-vehicles.md)（本卡新建）；EW-06 保险复制不变量见第 2 段
- 不许碰：既有 Registry ID / NBT 键 / SavedData；主通道 `RadarAddonNetwork`（374）；`ShipYardOps`、`deployKeepItems` 实现；VS 物理（只读 `VsPhysics`）

## 1 目标与玩家可见结果
OP 在 `/vsphys gui` → "活动"页管理活动载具；OP 准星对船出现青绿荧光框，按 F7 存入活动库（服务器文件）；OP 把载具绑定给玩家名、设 2 个 5×5 区块固定区或 1 艘锚定船；玩家（总开关开 + 非 OP 可用开）按 F6 在区内把车召唤到面前；阵亡后旧车消失、冷却结束可再召唤。活动车不能入库/回收/导出，拆块不掉落。

## 2 已证事实（文件:行号，基线 a46db9fa）
- vsphys GUI 页签 `client/screen/PhysDiagScreen.java:145-172`；动作要权限 3 `network/PhysDiagActionPacket.java:71`。
- 捕获唯一入口 `shipyard/FullShipIO.java:42`（captureKeepItems，吃世界）与 `:53`（snapshotKeepItems，不吃世界），已有战役单位拒绝；调用点：ShipYardOps 674/1312/1378（入库/回收/离线回收）、AircraftBayBlockEntity 200、BlueprintImportOps 68/92/138、DsLibraryOps 328、PhysAutoRemediation 261、ActivityOps 583、DsRtbExchange 41、DsHullCapture 23。
- 设计局放出 = `BlueprintImportScan.sanitize → FullShipIO.deployKeepItems`（`DesignBureauOps.java:503-508`）。
- EW-06 不变量：删船后的保险钩子只在 `VS2ShipOps.deleteShip` 一处（`VS2ShipOps.java:66-112`）；保单只跟库记录（`InsuranceHooks.retrieved/stored`）。活动实例入不了库 ⇒ 不会有保单线。
- 删后清掉落：`AiDiscardDropCleanup.snapshotItems/removeNewItems/scheduleDelayed`；捕获期掉落拦截 `ShipYardCaptureGuard` + `ShipYardCaptureDropEvents`。
- 独立通道样板 `bombsight/net/NordenNetwork`；世界线框样板 `client/BlueprintReviewWorldRenderer`。
- 无效试法：无（新功能）。

## 3 设计（定死）
- 服务端 `eventveh/`（全部顶层类）：`EventVehRules`（纯规则，无 MC 类型）、`EventVehIndex`（在场实例 id 瞬态索引）、`EventVehAction`（动作号）、`EventVehEntry/Zone/Live`（存档行）、`EventVehSavedData`（新键 `radaraddon_event_vehicles`，主世界）、`EventVehLibrary`（`<world>/radaraddon/event_vehicles/<uuid>.nbt` GZip，≤16 MiB，tmp+原子替换，UUID 文件名防穿越，2 条 LRU）、`EventVehOps`（全部操作，服务端主线程）、`EventVehEvents`（Forge 事件）。
- 网络：`radaraddon:event` 协议 1：0 C2S `EventVehActionPacket`（动作字节/条目 UUID/船 id/varint 参数/≤32 字文本，未知动作=null 丢弃）；1 S2C `EventVehStatePacket`（`EventVehStateView`：flags≤0xFF、冷却 0–600、条目≤64、每条绑定≤16、字符串定长上限，越界抛异常）。注册在 `RadarAddonMod` NordenNetwork 之后一行。
- 权限：管理动作 `opOnly` 先于分发拒绝；OP = 权限 3。速率：管理/召唤 1 次/秒，查询 200 ms。
- 采集：`canCapture`（OP + 采集模式）→ `verifyAimedShip`（同维、视线 `VsPhysics.rayShips` 160 格内或眼睛在船盒+4 内）→ 拒绝活动实例 → `snapshotKeepItems`（不吃原船）→ 写文件 → 记条目。
- 召唤：`canUse` → 绑定（OP 免）→ 冷却（OP 免）→ `zoneOf`（固定区：同维且区块切比雪夫 ≤2；锚船：`VsPhysics.pointToLocal` 到船坞坐标，盒中心 ±40、盒底 −8 至盒顶 +96）→ 读蓝图 → `keepItems ? 深拷贝 : sanitize` → 机头转向玩家朝向 → 召唤点（盒近边离玩家 ≥4 格，斜向按支撑长度）→ `checkSpace`（方块已加载且空气/可替换/流体；盒内无玩家；与他船按船本地体素逐格查）→ 删旧实例（删不掉则拒绝）→ `deployKeepItems` → 改名 → 发现附属船 → `putLive`（主+附属入索引）→ 冷却 = max(旧, now+冷却)。
- 阵亡（`LivingDeathEvent` LOW）：总开关开 + `deathCounts(pvpOnly, 被其他玩家杀)` → 起冷却；在场实例延后 1 tick 删（阵亡掉落先进世界，避免被掉落清理误删）。不自动刷车。
- 删实例 `deleteLive`：快照船盒+4 内已有物品 → `ShipYardCaptureGuard` 内删附属船、主船（`deleteShipConfirmed`，原因 DELETED_BY_SHIPYARD）→ 立即清新物品 + `scheduleDelayed` 多轮清。
- 防复制钩子：`FullShipIO.captureKeepItems/snapshotKeepItems` 开头 `EventVehIndex.isEventShip → return null`；`BreakEvent`（LOW，未被取消时）在活动实例上取消并在拦截窗口内置空气；`EntityJoinLevelEvent` 船坞内生成的 ItemEntity（非读盘）取消。
- 维护：开服 `reindex`；每 200 tick `sweep`（VS 船表确认 ABSENT 才删登记）；停服清索引/缓存/限速表。登录发状态（HUD 需要 isOp/采集模式）。
- 客户端 `client/eventveh/`：`EventVehClient`（状态/开界面）、`EventVehScreen`（420×268 vsphys 风格；admin 页签 库/绑定/区域/设置/召唤；玩家只召唤页）、`EventVehTarget`（选船、F7/F6、HUD 提示）、`EventVehWorldRenderer`（自有 BufferBuilder 线框，finally 恢复）、`EventVehKeys`。`PhysDiagScreen` 只加"活动"页签按钮。
- 明确不做：自动在复活点刷车；.vschem 导入；活动实例写 worldClaims；Eureka/VMOD 工具拆解拦截（需 jar，见第 7 段）。

## 4 验收（不许删改）
1. 离线：`python tools/ai/test_event_vehicles.py` → PASS（仿真 ≥300 项、变异 12/12 杀死、源码约束全过）。回归：在基线 a46db9fa 上源码约束"captureKeepItems/snapshotKeepItems lacks event-instance guard"失败（基线无 eventveh 包，整测跑不起来即失败）。
2. 编译：Grok 4.6 `compileJava` 通过；`reobfJar --offline` + `sealCores` 通过（合整合线时）。
3. 游戏（独立测试实例，不碰三包）：
   - a OP 开采集模式，准星对船出现青绿框与 F7 提示；按 F7 → 聊天"已保存"，库页出现条目；原船不变。非 OP 按 F7 无效。
   - b 对活动实例按 F7 → 拒绝；对活动实例用船坞入库/回收站/导出/工坊 → 全部拒绝且原车不动。
   - c 绑定玩家 B；B 不在区内召唤 → "不在召唤区"；进固定区 → 召唤成功、车在面前、容器为空。
   - d 锚定一艘大船，B 站在甲板上召唤 → 成功；锚船转向 90° 后在原世界坐标（已出区）召唤 → 拒绝。
   - e 前方有方块/他船/玩家 → 拒绝并给出原因；不删旧车。
   - f B 被 A 击杀 → 旧车 1 tick 内消失、无掉落物、B 的死亡掉落仍在；冷却期内召唤被拒，冷却后成功。摔死（只算 PVP）→ 车不删。
   - g 拆活动车方块（含箱子）→ 不掉落；爆炸打活动车 → 不掉落。
   - h 重启服务器 → 设置/库/绑定/区/冷却/在场车登记保留；手动 `/vs delete` 掉活动车后 10 s 内登记清除。
   - i 双端同 jar：旧客户端（无 event 通道或协议不符）连接被拒；GUI"返回"回到 vsphys。

## 5 自检
- [x] 已推送：E0 878d53e0、E1 0a561426、E2 349994c4、E3 见提交
- [ ] 编译通过 —— 未跑（容器无游戏库），Grok 4.6 补
- [x] 离线测试：`test_event_vehicles.py` PASS（303 项 + 12/12 变异）
- [x] 回归测试在旧代码上失败：基线无 `eventveh` 包与 FullShipIO 守卫，源码约束与 javac 均失败
- [x] 无吞异常（库读写失败记日志并返回原因）；静态状态停服清理（`onServerStopped`）
- [x] 协议/存档键/注册 ID：新增通道 `radaraddon:event` v1、新存档键 `radaraddon_event_vehicles`、新文件目录；未改既有
- [ ] 与整合线冲突文件：合并时由整合会话 `git merge-tree` 核对（改动共享文件：`FullShipIO` +4 行、`RadarAddonMod` +1 行、`PhysDiagScreen` +7 行）
- [x] 不违反 EW-06 不变量（删船走 `deleteShipConfirmed`；不新增删船旁路）

## 6 结果
- 做了：E0 策划卡；E1 服务端核心 + 防复制钩子 + 通道；E2 客户端界面/线框/键位；E3 本卡、TK-011、离线测试。
- 编译通过：未验。测试通过：离线 303 项 + 12/12 变异。游戏已验：无（全部第 4 段第 3 条待验）。
- 测试发现并修复：斜向看时召唤盒按"最大边/2"偏移会压到玩家 → 改为盒在视线方向的支撑长度。

## 7 风险与未知
- **Eureka 舵拆解 / VMOD 复制工具枪**：可把活动车变成世界实体方块或复制，绕过本卡钩子。需对应 jar 版本后加 mixin 拒绝（建议 EV-2）。
- 爆炸/破坏队列掉落依赖 `EntityJoinLevelEvent` 时掉落物仍在船坞坐标；若 VS 先把实体挪到世界再入世界，兜底失效 → 运行验 g。
- 删车后 `scheduleDelayed` 在 80 tick 内会清船盒+4 格内新出现的物品（含他人此刻丢的）；阵亡掉落已用延后 1 tick 避开。
- 活动实例不写 worldClaims：依赖归属的功能（myship、船 AI 核心敌我）对活动车可能不认主。
- 召唤读蓝图在主线程（一次 GZip 读 + LRU 2 条）；大船首召可能卡一下。
- 待用户确认项见 PL-010 第 7 段（自动给车、PVP 判定、OP 级别、锚区高度、剥空、上限、归属、.vschem、键位）及：召唤也起冷却、OP 召唤免冷却/绑定、采集只看采集模式。

## 8 审查结论
（审查者填）
