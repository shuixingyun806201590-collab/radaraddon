# TK-005 多级转台（嵌套 Create 结构）：同步、碰撞、拆装

- 状态：已修（源码 + 旋转代数测试），编译待 Grok，实机待验｜首次：2026-10-21｜最近复发：—｜耗时：约 1 轮（全量审计 + 修复）
- 关键词：转台 二级转台 多级结构 嵌套 骑乘 子结构 ordinance_tel 方位俯仰 客户端不转 冻住 碰撞错位 穿模 卡人 拆了方块错位 存档后子转台参数丢 俯仰反号 ContraptionRotationState asMatrix Matrix3d 塔吊 吊臂
- 牵涉模块：ordnance（`OrdinanceTelNestOps`、`OrdinanceTelNestControl`、`OrdinanceTelBlockEntity`）、mixin/create（`MixinControlledContraptionTelNest`、`…TelNestRender`、`MixinContraptionTelPassenger`）、mixin/cbc（`MixinPocTelNestController`）
- 相关：雷达天线同类伺服问题（`RadarAntennaBlockEntity`，`tools/ai/test_antenna_rotation.py`）；后续塔吊（吊臂回转 + 小车）直接套本卡架构。

## 架构（以后再做多级结构照这个装）

```
一级 ordinance_tel（真 BE，唯一 tick 源）
 └─ ControlledContraptionEntity（一级结构，Create 原生）
     ├─ 骑乘：ControlledContraptionEntity（二级转台，无 BE；控制器 OrdinanceTelNestControl）
     └─ 骑乘：PitchOrientedContraptionEntity（CBC 炮座；控制器 OrdinanceTelCbcControl）
```

| 职责 | 实现 |
|---|---|
| 子结构控制器 | `getController` mixin → `telController` → `controlFor`（两端各一份，WeakHashMap，键为实体） |
| 位置 | 座位 = 子结构接在父结构上的局部方块（`SEAT` / 实体 NBT `TelNestSeat`）；`nestSeat` = `parent.toGlobalVector(座位中心)`，每 tick `followSeat` |
| 局部→世界 | `applyRotation` mixin：`parent.applyRotation(rotate(local, 子角, 子轴))`，即 父∘子 |
| 世界→局部 | `reverseRotation` mixin：先 `parent.reverseRotation` 再反转子角 |
| 碰撞 | `getRotationState` mixin → `nestRotationState`：矩阵 = M(子)·M(父)（含父的 yawOffset），写进 `ContraptionRotationState.matrix` 缓存 |
| 渲染 | `applyLocalTransforms` mixin：座位补帧平移 → 父角 → 子角 |
| 伺服 | 服务端权威：`tickServo`（夹限、按 slew 步进）；客户端跑同一伺服，目标来自一级 BE 包里的 `TelNestServos`（按座位），只在新包且偏差 > 12° 时纠正 |
| 同步频率 | 一级 BE `syncNest`：命令签名（目标/速度/限位、CBC 姿态）变了才发（≥2 tick 间隔），子结构仍在转时每 20 tick 补一次 |
| 存档 | 子实体 NBT：`TelNestSeat` + `TelNestServo`（TelTarget/TelSlew/TelMin/TelMax/TelNestDriven）；读档先进 `RESTORED`，建控制器时取用 |
| 拆装 | 一级拆时 `disassembleRiders`：子结构位置按父 StructureTransform；同轴角度相加；异轴把父的 90° 转向烤进子方块，并把子轴改成 Rp·轴（带符号） |

## 根因（本轮修掉的）

1. 只同步一个俯仰值（`TelNestTarget/Angle`），客户端 tick 只伺服 `!yawAxis()` 的子结构 → 方位子转台在客户端永远不动（服务端在转，碰撞/交互错位）。
2. `nestRotationState` 把各轴角度相加；Create 的 `asMatrix()` 固定按 Rx(-x)·Ry(-y)·Rz(-z) 组合，而嵌套正确的是 M(子)·M(父)。当子轴在 x→y→z 顺序里排在父轴之后时就错，例如方位底座上轴为 Z 的俯仰（朝南北装的俯仰轴承）、X 轴底座上的 Y/Z 子结构。玩家站上去会被推开或穿模。最常见的 X 轴俯仰恰好是对的，所以以前看着“大多数时候正常”。
3. `parkControlled` 异轴拆装：父转向烤进了子方块，但子仍绕原世界轴转 → 两个角都非零时方块落错位。
4. 子控制器读档时用 `nbt=null` 重建，慢速、限位、目标全丢；`holdFrozen` 只是掩盖。
5. 一级 BE 写 `ord_tel_yaw/pitch` 存的是 Create 角（`yaw()/pitch()`），读回来却当世界角放进 `lastCmdYaw/Pitch` → 客户端与读档后 CBC 俯仰反号。
6. 一级转台客户端伺服乘 `ServerSpeedProvider` 并加 `clientAngleDiff/3`，转到目标附近会过冲来回抖（与雷达天线同病）。
7. 服务端每 tick 把子结构 slew 改回一级的 slew → GUI 单独设的子转台速度无效。
8. 生成/拆装/开火失败一律 `catch (Throwable ignored)`。

## 不变量（以后改代码不能破坏）

- 子结构的局部→世界只有一个定义：父∘子（`nestApplyRotation`）。渲染、碰撞（M(子)·M(父)）、`reverseRotation`、拆装都必须与它一致；改任何一处要跑 `test_tel_nest.py` 的代数校验。
- 服务端是唯一伺服权威；客户端只能跑同一伺服函数朝同步目标走，不得乘服务器速度系数、不得每 tick 拉向旧包角度（只在新包到达时比较）。
- 同步键是“座位”（子结构在父结构里的局部方块），不是实体 ID、不是轴向；新增子结构类型时同样按座位进 `writeServos`。
- 子控制器只能经 `controlFor` 创建（保证读档参数生效）；不要在别处 `new OrdinanceTelNestControl(..., null)` 后 `TEL.put`。
- `ord_tel_yaw/pitch` NBT 的含义是 Create 角，读入世界帧要过 `fromCreateYaw/Pitch`，且要在读 `TelRestYaw/TelPitchSign` 之后。
- 嵌套深度 2：只有一级是真 BE、会 tick；三级结构不会被驱动。要做更深的层级，先把 tick 源改成递归遍历乘客。
- 拆装只按 90° 取整（Create StructureTransform 规则），异轴必须同时改子轴和角度符号。
- 失败要 `warnOnce` 留日志，不得空 catch。

## 无效试法

- 只把同步频率加到每 2 tick 发整个 BE 包：俯仰能跟上，但方位子结构仍不同步，而且客户端每 tick 拿旧包角度比较，快速回转时会被拉回（旧代码就是这样）。
- 把各轴角度相加塞进 `ContraptionRotationState`：同轴嵌套正确，异轴有一半组合错（见根因 2）。

## 回归保护

- `tools/ai/test_tel_nest.py`：源码约定 + 旋转代数。全轴组合 360 例：M(子)·M(父) 都是 父∘子 的逆；旧的欧拉相加在“子轴排在父轴之后”的组合里全错；yawOffset 折算；异轴拆装 90° 情况全对。
- 日志：`[tel-nest] <位置> failed`（每类只打一次）。

## 复发记录

—
