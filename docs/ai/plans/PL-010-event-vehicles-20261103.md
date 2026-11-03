# PL-010 活动载具：OP 用 VMod 采集 VS 载具 → 绑定玩家 → 区内召唤 → 超距回收 + 冷却

- 类型：新点子评估（用户已定方向；11-03 用户修改默认设计，见第 7 段）
- 策划/执行：Claude Opus 5.5（执行会话 session_01AcTM7N1YiPL5HpukkYBz63）｜拍板：用户｜审查：普通审查，整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP（用户取消防复制后由 A 档降级）
- 基线：`integrate-20261014@a46db9fa`｜分支：`feat/event-vehicles`（只推分支，不合整合线、不开 PR、不部署、不跑 reobfJar）
- 状态：已拍板（第 7 段），E1–E3 按改版实现

## 1 问题
做一个"搞活动"功能：OP 在 `/vsphys gui` 里管理活动载具库，把载具绑定给玩家；玩家在指定区域召唤；玩家离开自己的车太远就算阵亡，车回收、冷却后可再召唤。不能伤存档和网络。

## 2 输入
- 用户原话要点（经整合会话转述，2026-11-03）：总开关在 vsphys GUI 且可开关"非 OP 是否可用"；阵亡后重新给载具、原残骸删掉、OP 可调复活时间；OP 准星对着 VS 实体时荧光包线 + 提示快捷键，以 VMod 服务器蓝图方式保存；OP 在 GUI 里把载具绑定给玩家名；玩家在 OP 设的两个 5×5 区块固定区之一，或以某 VS 实体（如航母）为中心的 5×5 区块范围内/其上召唤到面前；GUI/按钮遵循 vsphys 风格。
- 用户 11-03 修改（整合会话 02:26 / 02:39 两条）：阵亡 = 玩家与自己在场实例距离 >300 格（OP 可调）；取消全部防复制；蓝图必须用 VMod 服务器蓝图；A 档降为普通审查。
- 源码事实（基线 a46db9fa）：vsphys 页签 `client/screen/PhysDiagScreen.java:145-172`；独立通道样板 `bombsight/net/NordenNetwork`；世界线框样板 `client/BlueprintReviewWorldRenderer`；已有 `activity/` 包是"活动维"（独立维度），与本功能无关，本功能包名 `eventveh`、存档键 `radaraddon_event_vehicles`。
- 技术卡索引：已查。网络经验 `工作经验/lessons/network-capacity.md`（主通道满额，走独立版本通道、解码有上限）；`runtime-boundaries.md`（顶层类、自有 buffer、外部模组不硬引）。EW-06 保险不变量不再相关（不拦任何系统）。

## 3 现状判断
现有船坞是"玩家自己的船进出库"，arena 是一次性对战房间；都没有"OP 发车、玩家限区召唤、离车回收"的活动玩法。

## 4 方案与 VMod 取证
**取证**（下载 Modrinth `VMod-Forge-1.20.1-1.9.1.jar`（最新）与 `1.3.0`（旧交接提到的版本），CFR 0.152 反编译 `net.spaceeye.vmod.schematic.*`、`toolgun.modes.state.*`，以及内嵌 `valkyrien-ship-schematics` 的 `ShipSchematic`）：
- 采集：`VModShipSchematicV2Kt.makeFrom(IShipSchematicDataV1 schem, ServerLevel, ServerPlayer?, UUID, ServerShip origin, [CopySchematicSettings,] Function0 postSave)`。player 可空，纯服务端；会遍历与 origin 相连的全部船（`traverseGetAllTouchingShips`），在 `SchematicActionsQueue` 里分 tick 拷贝，完成后调 postSave。1.9.1 的 `CopySchematicSettings` 默认 `saveContainers=true, saveEntities=true`（`makeFrom$default` 掩码 0x10）；1.3.0 只有 6 参版本。
- 放出：`placeAt(schem, ServerLevel, ServerPlayer?, UUID, org.joml.Vector3d 中心, Quaterniondc, [PasteSchematicSettings,] Function1<List<ServerShip>>)`；1.9.1 默认 `loadContainers=true`（`placeAt$default` 掩码 0x20）。中心 = 包围盒中心（工具枪用 `hit + normal * info.maxObjectPos.y`）。
- 字节：`ShipSchematic.writeSchematicToBuffer(IShipSchematic) → ByteBuf`、`getSchematicFromBytes(byte[]) → IShipSchematic`；`IShipSchematicInfo.getMaxObjectPos()`（半尺寸）、`getShipsInfo()`（船数）。两个版本都有。
- 工具枪流程：服务端 `makeFrom` 后把字节发给客户端，客户端 `PlayerSchematics` 写到客户端目录 `VMod-Schematics/*.vschem`；粘贴时再上传。即"客户端参与"只是工具枪的存盘方式，**核心接口纯服务端可调**。
- 结论：用 VMod 接口在服务端采集/放出，字节直接存服务器文件 `<world>/radaraddon/event_vehicles/<uuid>.vschem`（与 VMod 客户端文件同格式），不经客户端、无 2 MB 包问题。全部反射接入（`EventVehVModBackend`），VMod 缺失或签名不符时功能禁用并在界面/聊天提示原因。存取层是接口 `EventVehBackend`，以后可换实现。

**采用方案**（已实现）：服务端 VMod 蓝图文件库 + 独立 SavedData + 独立通道 `radaraddon:event` 协议 1。只给 `PhysDiagScreen` 加一个页签按钮、`RadarAddonMod` 注册一行。不碰既有存档键/Registry/主通道/VS 物理（只读 `VsPhysics`）。

## 5 设计要点（按用户 11-03 改版）
1. 设置（SavedData，OP 在 vsphys"活动"页改）：总开关 关；非 OP 可用 关；OP 采集模式 开；复活冷却 30 s（0–600）；超距判定 300 格（32–4096）。OP = 权限 2。
2. 采集：只 OP + 采集模式（总开关关也能备车）；客户端准星选船 → 服务端复核同维、视线 160 格内或眼睛在船盒+4 内 → VMod `makeFrom`（含容器/弹药，不剥空）→ 写 `.vschem`，≤16 MiB，库 ≤64 辆。记录采集时船 +X 轴方向角与 OP 视线方向角（召唤朝向用）。
3. 库/绑定：改名（≤32 字）、删除（文件同删）、绑定/解绑玩家名（每辆 ≤16 人，一人可绑多辆）。
4. 召唤区：固定区 2 个（OP 站位所在区块为中心 5×5 区块）+ 锚定船 1 艘（船本地坐标下包围盒中心 ±40 格见方，**包围盒上下各 +32 格**，随船平移旋转）。
5. 召唤：资格 → 绑定（OP 免）→ 复活冷却（OP 免）→ **10 s 防连点** → 区内 → 读蓝图 → 前方保守盒空位检查（世界方块、他船体素、玩家）→ 删旧实例（**单实例**，删不掉则拒绝，**不起冷却**）→ VMod `placeAt`（朝向 = 采集时船朝向 + 召唤者与 OP 视线夹角）→ 回调登记全部新船。
6. **阵亡 = 超距**：每秒检查在线玩家与自己实例任一船**世界包围盒最近点**的距离；> 超距格数，或玩家与实例不在同一维度 → 删实例 + 开始复活冷却；冷却后到召唤区手动召唤。离线不判，上线后下一次检查再判。死亡事件不触发任何事。
7. 不做防复制：不剥空、拆块照常掉落、船坞/回收/保险/封存/导出照常（OP 自己检查）。
8. 网络：`radaraddon:event` 协议 1：0 C2S 动作包、1 S2C 状态包；字段有界、解码校验。主通道 374 不加包。
9. 持久化：新 SavedData，不改旧格式；重启后设置/库/绑定/区/冷却/在场实例 id 保留，每 10 s 清理船已不存在的登记。

### UI 规格（ui-card 要点）
- 入口：vsphys 页签行末尾"活动"（SelectableButton 34×16，left+282）→ 活动界面；"返回"回到 vsphys（保留原状态）。
- 活动界面 420×268，vsphys 同款底板/标题/芯片（VMod 缺失时红色芯片）。页签：库、绑定、区域、设置（总开关/非 OP/采集模式、冷却 ±1/10/60、超距 ±10/100/500、清除全部在场）、召唤。
- 玩家召唤面板（F6）：我的载具、区内状态、冷却倒计时、召唤、收回。
- HUD：OP + 采集模式时准星船画青绿脉动线框（自有 buffer），下方提示"[F7] 保存为活动载具：船名"。

## 6 拆卡
- E1 服务端核心｜E2 客户端｜E3 任务卡 [EV-1](../tasks/2026-11-03-event-vehicles.md) + 离线测试 `tools/ai/test_event_vehicles.py`｜E4 Grok 4.6 编译 + 独立测试实例实机（不碰三包）。

## 7 拍板（用户已确认，11-03 经整合会话）
1. 阵亡判定 = 超距 300 格（OP 可调；跨维度算超距；离线不判、上线再判）；不看死亡事件/PVP；不自动给车，冷却后手动召唤。
2. 取消全部防复制（不剥空、拆块掉落、船坞/回收/保险照常）；只保留权限/开关/绑定/区域/冷却/速率校验与单实例。
3. 蓝图用 VMod 服务器蓝图（取证见第 4 段，纯服务端可调）。
4. OP 级别 2；锚区竖直 = 锚船包围盒上下各 +32；库 64 辆 / 单个 16 MiB；不做 .vschem 导入；键位 F7 采集 / F6 召唤（可改）。
5. 主动召唤不起冷却（只有超距起冷却），加 10 秒防连点；OP 召唤不受冷却/绑定限制；采集只看"采集模式"开关。
6. Eureka 舵拆解 / VMod 工具枪等风险不处理。
7. 审查降为普通审查（整合会话）。

## 8 回顾
实测后补。
