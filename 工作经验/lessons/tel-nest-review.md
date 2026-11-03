# 多级转台：紧包围盒 / 子级被一级 BE 认领 / 转过后再组装吞世界 / WeakHashMap 值引键

- 状态：源码修复 + 离线测试；编译待 Grok，游戏待验
- 适用范围：`ordnance/OrdinanceTel*`、Create 0.5.1.j 轴承结构；2026-11-03
- 检索词：转台 嵌套 五级 包围盒 站不住 掉下去 点不到 客户端一级不转 子级跳到轴承 吞方块 吞甲板 右键组装 内存泄漏 WeakHashMap 炮座落错位 限位丢
- 来源：[审查](../../docs/ai/reviews/2026-11-03-tel-nest-review.md)；`tools/ai/test_tel_nest_review.py`；[TK-005](../tech/TK-005-nested-contraption.md)

## 事实与根因
- Create 的碰撞 / 点击 / 实体搜索都按**实体盒**算，盒不随转动变。`BearingContraption.assemble` 用 `expandBoundsAroundAxis` 把盒做成绕轴对称；我们剥离子级后 `rebuildBounds` 用紧盒覆盖了它 → 不对称结构转过去就"出盒"。
- 子级实体的 `controllerPos` = 一级 TEL 方块。客户端先收到子级 spawn 时 `getVehicle()` 为空，我们的 `getController` mixin 放行 → Create 回退到方块实体 → `MechanicalBearingBlockEntity.attach` 认领子级并拖到锚点，真正的一级随后被拒绝。
- 挂点 `worldPos`/`assemblyPos` 是组装帧坐标。结构转过后 `assembleNestAt`/`ensureNestedDriven` 仍按这些坐标做世界搜索与 `removeBlocksFromWorld`。
- `WeakHashMap<Entity, Ctrl>` 的 Ctrl 强引用 Entity → 永不回收；区块每卸载一次漏一份结构。
- 烤入旋转只转了方块，没转 `stabilizedSubContraptions`，Create 按它摆 CBC 炮座。

## 修复与无效尝试
- `rebuildBounds`/`readNBT` 后重新 `expandBoundsAroundAxis`；`telController` 对带 `TelNestSeat` 的实体直接给控制器，`OrdinanceTelBlockEntity.attach` 拒绝嵌套子级；`atAssemblyPose`（挂点现世界中心 vs 组装帧中心 < 1 cm）守住 `assembleTelSub`/`spawnCbc`；控制器改 `WeakReference`，拆装时所有节点清表；`bakeFacing` 同步转 `BlockFace`；停放前把子级限位/慢速写回宿主方块表（既有键）。
- 不要用"距离 < 0.1 格"当静止判据：半径 1 格的挂点转 3° 只动 0.05 格。
- 不要把 `expandBoundsAroundAxis` 去掉换成球：一级是 Create 原生结构，按它的约定走。

## 下次如何验证
见审查文档"游戏内复测步骤"6 条；改任何一处先跑 `test_tel_nest_review.py` + 三个 tel 测试。

## 定位入口
`OrdinanceTelNestOps`（atAssemblyPose / stashServo / bakeFacing / telController / isNestedChild）、`OrdinanceTelContraption.expandAroundAxis`、`OrdinanceTelBlockEntity.attach`。
