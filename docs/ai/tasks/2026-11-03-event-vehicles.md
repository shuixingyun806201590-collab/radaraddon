# EV-1 活动载具：OP 用 VMod 采集 VS 载具 → 绑定玩家 → 区内召唤 → 超距回收 + 冷却

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（按用户 11-03 改版重做 E1–E3 已推分支；编译与实机待 Grok 4.6）
- 来源：策划卡 [PL-010](../plans/PL-010-event-vehicles-20261103.md)（第 7 段用户已确认）
- 执行：Claude Opus 5.5 / 高（会话 session_01AcTM7N1YiPL5HpukkYBz63）；允许替代：无
- 准入：能推 GitHub；本容器无游戏库，**compileJava / reobfJar / 进游戏由 Grok 4.6 补**
- 审查：普通审查，整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP（用户取消防复制后由 A 档降级）；不是执行会话
- 基线：`integrate-20261014@a46db9fa`｜分支：`feat/event-vehicles`（初版 E0 878d53e0 / E1 0a561426 / E2 349994c4 / E3 410a6c83；改版见提交记录）
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 相关技术卡：[TK-011](../../../工作经验/tech/TK-011-event-vehicles.md)（VMod 服务器蓝图接法）
- 不许碰：既有 Registry ID / NBT 键 / SavedData；主通道 `RadarAddonNetwork`（374）；船坞/回收/保险（用户定不拦截）；VS 物理（只读 `VsPhysics`）

## 1 目标与玩家可见结果
OP 在 `/vsphys gui` → "活动"页管理活动载具；OP 准星对船出现青绿荧光框，按 F7 用 VMod 存入活动库（服务器文件，含弹药）；OP 绑定玩家、设 2 个 5×5 区块固定区或 1 艘锚定船；玩家（总开关开 + 非 OP 可用开）按 F6 在区内把车召唤到面前；玩家离车超过 300 格（或换维度）= 阵亡，车回收、冷却后可再召唤。

## 2 已证事实
- vsphys 页签 `client/screen/PhysDiagScreen.java:145-172`；独立通道样板 `bombsight/net/NordenNetwork`；线框样板 `client/BlueprintReviewWorldRenderer`。
- VMod 取证（CFR 反编译 VMod-Forge-1.20.1 1.9.1 与 1.3.0）：`VModShipSchematicV2Kt.makeFrom/placeAt`（ServerPlayer 可空、纯服务端、`SchematicActionsQueue` 异步回调），1.9.1 有 `makeFrom$default`(9 参，掩码 0x10)/`placeAt$default`(10 参，掩码 0x20)，1.3.0 只有 6/7 参版本；`ShipSchematic.writeSchematicToBuffer/getSchematicFromBytes`；1.9.1 默认 saveContainers/loadContainers=true；工具枪把字节发给客户端存 `VMod-Schematics/*.vschem`。细节见 PL-010 §4。
- 删船 `VS2ShipOps.deleteShipConfirmed`（含 EW-06 保险钩子，照常触发）。
- 无效试法：召唤盒前推按"最大边/2"或"半径 r"时，斜向看会压到玩家（离线测试两次抓到）→ 前推 = 保守方盒在视线方向的支撑长度 r(|dx|+|dz|)。

## 3 设计（定死）
- 服务端 `eventveh/`（全部顶层类）：`EventVehRules`（纯规则）、`EventVehIndex`（在场实例船 id，只本功能用）、`EventVehAction`、`EventVehEntry/Zone/Live`、`EventVehSavedData`（新键 `radaraddon_event_vehicles`）、`EventVehLibrary`（`<world>/radaraddon/event_vehicles/<uuid>.vschem`，≤16 MiB，tmp+原子替换，UUID 文件名）、`EventVehBackend`（存取层接口）+ `EventVehVModBackend`（反射、`Proxy` 实现 Kotlin FunctionN、VMod 缺失 → `unavailableReason`）、`EventVehSchem`（采集结果）、`EventVehOps`、`EventVehEvents`。
- 网络：`radaraddon:event` 协议 1：0 C2S `EventVehActionPacket`（动作字节/条目 UUID/船 id/varint/≤32 字文本，未知动作丢弃）；1 S2C `EventVehStatePacket`（flags≤0x3F、冷却 0–600、超距 32–4096、后端原因≤64、条目≤64、每条绑定≤16，越界抛异常）。
- 权限：管理动作 opOnly 先拒；OP = 权限 2。速率：管理/召唤 1 次/秒，查询 200 ms；每人同时只有一个 VMod 异步请求（60 s 超时）。
- 采集：`canCapture` → 后端可用 → 库未满 → `verifyAimedShip` → 记船 +X 方向角与 OP 视线角 → `BACKEND.capture`（VMod makeFrom，回调里写文件、记条目）。
- 召唤：`canUse` → 后端可用 → 绑定（OP 免）→ 复活冷却（OP 免）→ 10 s 防连点 → 无进行中请求 → `zoneOf`（固定区 / 锚船本地盒 ±40、上下 +32）→ 读文件 → `inspect`（半尺寸）→ `summonCenter/summonBox` → `checkSpace` → 删旧实例（删不掉拒绝；不起冷却）→ `BACKEND.spawn`（yaw = `spawnYaw`）→ 回调 `putLive` 全部新船、改名。
- 超距（阵亡）：每 20 tick `checkLeash`：在线玩家；不同维 → 判定；同维取实例各船世界包围盒最近点最小距离 > 超距 → 删实例 + `extendCooldown`；查不到船不判（交 `sweep`）；离线不判。
- 维护：开服 `reindex`；每 200 tick `sweep`（全部船 ABSENT 才删登记）+ 清超时请求；停服清静态表；登录发状态。
- 客户端 `client/eventveh/`：`EventVehClient`、`EventVehScreen`（vsphys 风格；admin 页签 库/绑定/区域/设置/召唤；玩家只召唤页）、`EventVehTarget`、`EventVehWorldRenderer`（自有 BufferBuilder，finally 恢复）、`EventVehKeys`（F7/F6）。`PhysDiagScreen` 只加"活动"页签。
- 明确不做：防复制（不剥空/不拦拆块掉落/不拦船坞回收保险导出）；死亡事件处理；.vschem 导入；Eureka/VMod 工具枪拦截。

## 4 验收（不许删改）
1. 离线：`python tools/ai/test_event_vehicles.py` → PASS（仿真、变异全杀、源码约束全过）。回归：基线 a46db9fa 无 `eventveh` 包，测试必失败。
2. 编译：Grok 4.6 `compileJava` 通过；合整合线时 `reobfJar --offline` + `sealCores` 通过。
3. 游戏（独立测试实例，不碰三包；装 VMod）：
   - a OP 开采集模式，准星对船出现青绿框与 F7 提示；按 F7 → "正在用 VMod 采集…" → "已保存"，库页出现条目（船数/尺寸）；原船不变；世界目录出现 `.vschem`。非 OP 按 F7 无效。
   - b 带弹药/容器的载具采集后召唤，容器内容仍在。
   - c 绑定玩家 B；B 不在区内召唤 → "不在召唤区"；进固定区 → 召唤成功、车在面前、朝向随 B 视线。
   - d 锚定大船，B 站在甲板上召唤 → 成功；锚船转向/移动后，B 在锚区外 → 拒绝。
   - e 前方有方块/他船/玩家 → 拒绝并给出原因；旧车不删。10 s 内连点召唤 → "召唤太频繁"。
   - f B 召唤第二辆 → 旧车先消失（单实例），无冷却。
   - g B 离车 >300 格（或进下界）→ 1 秒内车消失、提示冷却；冷却内召唤被拒，冷却后成功。B 下线、车留着；B 上线时若已超距 → 回收。B 死亡本身不触发回收。
   - h 重启服务器 → 设置/库/绑定/区/冷却/在场车登记保留；手动删掉活动车后 10 s 内登记清除。
   - i 不装 VMod 启动：不崩，活动界面红色"VMod 缺失"，采集/召唤提示未安装。
   - j 双端同 jar；旧客户端（无 event 通道）连接被拒；GUI"返回"回到 vsphys。

## 5 自检
- [x] 已推送（见提交记录）
- [ ] 编译通过 —— 未跑（容器无游戏库），Grok 4.6 补
- [x] 离线测试 PASS（1573 项仿真 + 20/20 变异 + 源码约束）
- [x] 回归测试在旧代码上失败（基线无 eventveh 包）
- [x] 无吞异常（VMod 调用失败记 error 日志并回原因）；静态状态停服清理
- [x] 协议/存档键/注册 ID：新增通道 `radaraddon:event` v1、新存档键、新文件目录；未改既有
- [ ] 与整合线冲突：合并时整合会话 `git merge-tree` 核对（共享文件：`RadarAddonMod` +1 行、`PhysDiagScreen` +7 行；`FullShipIO` 已恢复原样）

## 6 结果
- 初版（防复制 + FullShipIO 蓝图 + 死亡事件）按用户 11-03 修改整体改版：撤掉 FullShipIO 两行守卫、拆块/掉落拦截、剥空、死亡路径；蓝图换 VMod；加超距判定、10 s 防连点、OP 2、锚区 ±32。
- 编译通过：未验。测试通过：离线全过。游戏已验：无（第 4 段第 3 条全部待验）。

## 7 风险与未知
- VMod `placeAt` 的旋转是否就是"原点船的世界旋转"（据反编译推断）；若不是，召唤朝向会偏 → 验 c。
- VMod 异步队列在服务端 tick 里推进；回调线程按 `server.execute` 回主线程处理。
- 召唤空位检查用保守方盒（半径 = hypot(hx,hz)），长条载具可能被判"空间不够"偏严。
- 实例不写 worldClaims（不归属玩家），依赖归属的功能对活动车可能不认主。

## 8 审查结论
（审查者填）
