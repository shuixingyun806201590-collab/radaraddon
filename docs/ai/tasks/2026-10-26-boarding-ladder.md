# BL-1 战斗机登机梯：可推动、1～3 格升降的实体登机梯

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户 2026-10-26（原话见第 1 段），GPT 美术 `art/boarding-ladder-20261026@0d3d1995`
- 执行：Claude（本会话，Opus 5.5 / 高）；允许替代：无
- 准入：能推送 GitHub。本环境无仓库 `libs/`，整包 `reobfJar` 交 Grok；新类用临时 ForgeGradle 工程对真实 Forge 1.20.1-47.2.0 编译（第 5 段）
- 审查：Claude Fable 5.1 / 最高（新实体 + 新注册 + 新 NBT + 反射服务端字段）；专责验收：无
- 基线：`integrate-20261014@296a7ef4`｜分支 `feat/contest-front-v2`（完成后合入 `integrate-20261014`）
- 部署：本卡不部署；合入整合线后由 Grok 4.6 构建部署
- 相关技术卡：已查技术卡索引无同类；经验：[可站立实体](../../../工作经验/lessons/standable-entity-parts.md)（本卡新增）、[VS 车轮](../../../工作经验/lessons/vs-wheels.md)
- 不许碰：既有 Registry ID / NBT / 协议与通道；VS 物理

## 1 目标与玩家可见结果
用户原话："gpt 应该又做了一个美术资产 是登机梯 … 如果是实体的话又不好做碰撞箱让玩家踩上去 方块的话又会阻碍 vs 实体 而且还要能推着移动 又要能升降调节高度"；方案（实体 + 多部件碰撞）经用户"直接实现 然后合进"。

进游戏：创造栏"战斗机登机梯"，右键地面放下（踏台朝玩家看的方向）。
- 能从后侧台阶一级级走上 1～3 格高的踏台，两侧有护栏，前方（朝飞机）敞开。
- 右键梯子（台阶/踏台/护栏）：自动对准前方的舱门/甲板高度（世界方块或 VS 船），找不到就升半格（到 3 后回 1）；潜行右键梯子降 1/4 格。踏台按美术的 0.5 格/秒升降，人站在上面会被一起抬起。
- 右键底盘：抓住推着走（登梯在玩家前方、朝玩家看的方向，轮子转、支脚收起）；再右键或走远自动松手。潜行右键底盘：收回物品。梯上有人时不能推、不能收。
- VS 飞机与登梯互不阻挡（实体不参加 VS 船的物理碰撞）。

## 2 已证事实
- Forge 1.20.1-47.2.0（javap，official 映射）：`Level.getEntities(Entity, AABB, Predicate)` 先查分区实体，再**遍历本维度全部 `getPartEntities()`**，按部件自己的包围盒相交加入（不依赖父实体所在分区）；`ServerLevel`/`ClientLevel` 的 `EntityCallbacks` 在跟踪开始时登记 `isMultipartEntity()` 的 `getParts()`；交互包用 `ServerLevel.getEntityOrPart(id)`；`Entity.ENTITY_COUNTER` 为 protected；`Entity.setBoundingBox` public final。
- 原版碰撞：`getEntityCollisions` 对 `canBeCollidedWith()` 为真的实体用其包围盒做实心形状（船/潜影贝同理），可上 0.6 格台阶。
- 原版飞行踢出：`ServerGamePacketListenerImpl` 的 `noBlocksAround` 只看方块；站在实体上离地 >0.55 格超过 80 tick，未开 allow-flight 的专用服会踢人。字段 `aboveGroundTickCount` = SRG `f_9737_`（srg 与 official 两份 jar 字段次序对照）。
- 美术 build.py `pose(h)`：8 节伸缩梯 `stage_i` 平移 `((h-1)·0.5·i/8, (h-1)·i/8, 0)`，两根后撑绕 Z 转、内外套管沿撑杆伸长；踏台顶 = h；静止姿态 = h=1；模型 X 朝飞机、Y 上、Z 横向。

## 3 设计（已实现）
- `vehicle/ladder/`（全部顶层类）：
  - `BoardingLadderGeometry`（纯数学，无 MC）：61 个碰撞格（底盘 15、入口踏板 4、7 级踏板各 4、踏台 8、护栏 6），每格 `{cx,y0,cz,hx,hz,高,种类}`；旋转后取外接轴对齐盒；`rig(h, feet, wheel)` 给渲染的 22 个节点位移/转角（与 build.py 同式）；对舱门探测的候选高度、`frontX`、半格步进。
  - `BoardingLadderEntity`：同步 HEIGHT/TARGET/ROLLING；服务端推行（目标点在推者前 2.1 格，限速 0.3 格/tick，转向 9°/tick，>5 格松手）、重力；高度 0.025 格/tick 逼近目标；双端每 tick 放置部件盒，站在某格上的实体按该格位移 `move(MoverType.SHULKER)`；服务端站梯玩家清零 `aboveGroundTickCount`（ObfuscationReflectionHelper，找不到只告警一次）；对舱门：从高到低每 1/8 格在该高度踏台前沿前 0.3 格向下短射线（`WorldShipRayClip.clip`，含 VS 船），面在候选 ±0.3 内且上方 1.5 格无阻挡即取；客户端位置/朝向 3 tick 插值；保存 Height/Target。
  - `BoardingLadderPart`（Forge `PartEntity`）：实心、可点，交互/攻击转父实体；id = 父 id + 1 + 序号（双端一致，同末影龙）。
  - `BoardingLadderItem`、`BoardingLadderRegistry`（新 id：实体、物品 `boarding_ladder`；主创造栏自动收录）。
  - `client/BoardingLadderRenderer`/`BoardingLadderClient`：美术网格按实体朝向转 `-(yaw+90)°`，`VehiclePose(names, moves)` 驱动节点。
- 共用改动：`VehiclePose` 增加 `(names, moves)` 构造（节点平移 + 绕模型 Z 轴转），`VehicleNode.draw` 应用之；战役车辆不传时行为不变。
- 资产：`tools/ai/import_rigged_gltf.py`（按节点完整 TRS 烘焙、保留层级）→ `vehicle_models/boarding_ladder.json`（1010 三角）；贴图 `textures/vehicle/boarding_ladder.png`（美术 palette）；物品图标 16×16（美术配色手绘）。
- 明确不做：VS 船上运输登梯（放在船上会随船吗：不会，实体不跟船）；梯子自身碰撞 VS 船以外的实体推挤；多人同时推。

## 4 验收（不许删改）
1. 渲染与美术一致 → `python tools/ai/test_boarding_ladder.py`：rig 与 build.py pose(h) 在 7 个高度一致（≤1e-5），后撑套管按 VehicleNode 的施加方式落在美术位置（≤1e-3）；所有 rig 节点在转换网格里。
2. 能走上去 → 同测试：41 个高度，每级上升 ≤0.6（实测最大 0.312），前后踏板无够不着的间隙，踏台顶 = 高度，护栏在两侧且净宽 ≥0.7；碰撞踏板落在美术踏板上。
3. 朝向 → 同测试：模型 +X = 实体朝向；转角下世界盒包住转后的格角。
4. 交互逻辑 → 同测试：半格步进 3→1 回绕；探测候选 3→1 每 1/8；只取候选附近的面。
5. 接线 → 同测试（源码契约）：注册、渲染、多部件、搬运、飞行踢出保护、存档键、语言、模型贴图、无 lambda。
6. 编译 → 临时 ForgeGradle（Forge 1.20.1-47.2.0、official 映射）`compileJava` BUILD SUCCESSFUL（第 5 段）。
7. 游戏内（交整合卡）：
   - a 放下后外观、朝向正确；1/2/3 格时伸缩梯、后撑与碰撞一致（走上去脚不悬空、不陷入）。
   - b 从后侧走上踏台；站在踏台上升降时人被平稳带起、不被卡进台阶；护栏挡住侧面。
   - c 推行：右键底盘推着走、转向、松手；轮子转、支脚收放；梯上有人时拒绝推/收。
   - d 推到 VS 飞机舱门旁右键：踏台对齐门槛高度；飞机滑行不被登梯挡住。
   - e 专用服（allow-flight=false）站在 3 格踏台上 10 s 不被踢；日志无 `[BoardingLadder]` 告警。
   - f 存档重进：高度保留；多人可见一致。

## 5 自检
- [x] 已推送：见第 6 段
- [x] 编译：临时 ForgeGradle 工程（Forge 1.20.1-47.2.0、official 映射、JDK 17）把 `vehicle/ladder/**`、`VehicleModels/VehicleNode/VehiclePose` 原样复制，`WorldShipRayClip` 用同签名桩、`WorldShipRayHit/Kind` 原样 → `compileJava --offline` BUILD SUCCESSFUL。`RadarAddonMod` 一行注册未在此编译；整包 `reobfJar` 交 Grok
- [x] 测试：`test_boarding_ladder.py` 全过；`test_contest_mlrs/strike`（VehiclePose 改动的共用方）全过
- [x] 回归测试在旧代码上失败：新功能，基线无这些类/资源
- [x] 无吞异常：反射失败告警一次并退化为需 allow-flight；新增静态状态仅反射字段缓存
- [x] 注册：新增实体/物品 `boarding_ladder`；旧 ID、协议、存档键未动（实体自身 NBT 新键 Height/Target）

## 6 结果
- 做了：第 3 段全部。编译与替身/源码测试见第 5 段；游戏运行全部待验（第 4 段第 7 条）。

## 7 风险与未知
- 站立判定容差 0.06 格：高延迟时本地玩家与服务端格子位置不同步，升降瞬间可能有轻微抖动。
- 推行时实体自身 1.5×0.5 碰撞盒与 VS 船碰撞（VS 让实体撞船体方块）：机身很低时底盘前端可能钻不进机腹下。
- 部件总数 61：Forge 每次实体查询都遍历全维度部件；同一维度放几十架登梯会增加查询成本。

## 8 审查结论（审查者填）

## 9 BL-2 返修：松手与调高冲突（用户 10-26，同执行者）
用户原话："登机梯的问题是松手右键判定有问题 总是和调节高度冲突"。
根因（读码）：推行时登梯在玩家前方 2.1 格、后侧朝玩家，准星最先碰到的是入口踏板/低级踏板（种类 TREAD）而不是 0.31 高的底盘，右键被当成"升半格"；且按住右键每 4 tick 重发一次交互，一按会连续切换推/放或连升几级。
改法（`BoardingLadderEntity.interactPart` 顺序）：
1. 同一玩家 `CLICK_GAP`=8 tick 内的重复点击只吞掉（按住不放算一次，持续按住一直吞）。
2. 推行者点登梯任意部件（含潜行）= 松手，不再进入调高/收起。
3. 抓取区 = 底盘 15 格 + 底盘上的入口踏板 4 格（`BoardingLadderGeometry.grip`），其余踏板/踏台/护栏才是调高。
物品说明改为"右键底盘或后踏板推着走；推着时右键梯子任意处松手"。

验收（新增，不改第 4 段）：
1. `test_boarding_ladder.py`：抓取格恰为 0–18（底盘 + 入口踏板，入口踏板顶 <0.6）；CLICK_GAP 在 4 tick 重发间隔之上；源码顺序：重复过滤 → 推行者任意点击松手 → 按格分抓取/调高；togglePush 只负责抓。
2. 游戏内（待验）：推着走时对准任意部位右键能一次松手、高度不变；按住右键不连跳；从后侧右键后踏板能抓起；松手后右键踏板正常调高。

自检：`test_boarding_ladder.py` 全过；`vehicle/ladder/**` 临时 ForgeGradle `compileJava` 通过；仅改实体交互与语言文本，无新 ID/NBT/协议。
