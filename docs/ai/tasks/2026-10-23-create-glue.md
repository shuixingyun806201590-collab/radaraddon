# CG-01 本模组方块在机械动力结构/强力胶下失效

- 执行者：Claude Opus（已实现第 3 段）；审查者：Grok 4.6（实测）。来源：用户 10-23"部分结构用机械动力强力胶粘成结构有时候会失效或者失败，看看社区和官方的样本和方案"。
- 代码：`compat/create/RadarCreateMovement.java`（common setup 注册）。测试：`tools/ai/test_create_movement.py`。

## 1 官方规则（Create 0.5.1.j，分支 `mc1.20.1/0.5.1`，读源码）
- `Contraption.moveBlock`：方块"无需移动"（`isMovementNecessary` 为假：碰撞箱为空或可替换）直接跳过——**粘了胶也不带**；强力胶选区 `isValidFace` 也拒绝这类面（服务端静默丢弃选区）。官方出口：`BlockMovementChecks.registerMovementNecessaryCheck` 或标签 `create:movable_empty_collider`。
- 邻块 `movementAllowed` 为假（`PushReaction.BLOCK`、硬度 -1、`create:non_movable`）时静默留下，不报错。
- 胶是 AABB 实体：两块中心须在同一胶盒内；选区上限约 24 格；`maxBlocksMoved` 2048；结构数据超 2 MB 不同步（不可见无碰撞）。原版活塞推动或模组挪动胶实体会删胶。
- 多方块：官方做法是 `registerAttachedCheck` 让整体互相连带（储罐/保险库），坐标存相对偏移 + `ITransformableBlockEntity` 处理旋转；Create 不改写其他绝对坐标。拆装按 HashMap 顺序逐块放回，依赖支撑的方块要 `create:brittle`。
- VS：船体组装不复制强力胶（Create-Interactive-Issues#100、Eureka#319），入库/部署后需重新上胶；VS 2.3 搬方块时 `onRemove` 的 isMoving 为 false。
- 社区相关：Create #5334/#2176（缺 brittle 方块拆装时掉落）、#7128（BLOCK 推动反应不可移动）、#9025（旋转后多方块 NBT 错位）、#5420（目标格不可破坏时丢 NBT）。

## 2 本模组排查
- 22 种方块 `noCollission()`：所有挂架（rack / mixed* / AGM / 小炸弹 / 滑翔炸弹）、远程火箭挂点、反制发射器、喷火器炮管、座椅；另有鬼影装饰、部分发射架碰撞格形状为空。→ Create 一律不带、胶也粘不上（主因）。
- 发射架/垂发：碰撞格存相对根偏移并随 FACING 旋转（已对），但未声明连带，胶盒没覆盖全部格子时只搬走一部分。
- 未处理（记录）：弹药库多方块存控制方块/成员**绝对坐标**，搬动后需重组；布雷轨道 `PushReaction.BLOCK`，Create 不搬（链条存绝对坐标，放开前需改相对）；告警器绑定天线存绝对坐标。

## 3 已做
- `registerMovementNecessaryCheck`：上述无碰撞方块与发射架碰撞格算"需要移动"（只对这些类 SUCCESS，其余 PASS）；火焰效果方块不放开。
- `registerAttachedCheck`：发射架根与其碰撞格（解析到同一根）互相连带，粘到任一格整台带走。

## 验收（实测，不许删改）
1. 轴承/龙门上把挂架、反制发射器、座椅与普通方块一起上胶，启动：全部随结构移动，停下后原样放回、弹药仍在。
2. 用强力胶框选包含挂架的区域：选区不再被拒。
3. 只给垂发/SAM 发射架的一部分上胶：整台一起移动，放回后碰撞格完整、能装填发射。
4. 火焰地面效果不被带走。
