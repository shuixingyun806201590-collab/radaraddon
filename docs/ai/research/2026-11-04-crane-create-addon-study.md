# 扁平吊机对照学习：Create 机械轴承、CBC 炮座、其它附属（2026-11-04）

用户 11-04："你再考虑要么就是学习机械动力其他的附属mod怎么做的 高版本的也行学习思路 确保能用"。
执行：Claude Opus 5.5。证据：Create 0.5.1 jar（javap，`scratchpad/createref/create.jar`）；Create Big Cannons 源码（`Cannoneers-of-Create/createbigcannons`，分支 `create-v6-1.21.1`，提交 46a5d2a，只读浅克隆）；网页检索。

## 1 有没有现成的吊机附属
- 检索没找到给 Create 加"变幅 / 伸缩吊机"的附属。createmod.com 的 crane 标签都是玩家原理图，不是模组。
- 多轴的现有做法分两类：
  - 物理派：Create Aeronautics / Sable、Valkyrien Skies 系附属。会给物理帧加负担，用户不要（PL-013）。
  - 控制器派：CBC 炮座、Create 自己的轴承 / 活塞 / 绳索滑轮 / 龙门架。一个方块实体驱动一个结构实体，不用物理。扁平吊机属于这一派。

## 2 CBC 炮座（两轴：偏航 + 俯仰，同一个结构实体）
- `CannonMountBlockEntity extends KineticBlockEntity implements IDisplayAssemblyExceptions`：
  - 方块实体是唯一的 tick 源，每 tick 由 Create 转速算偏航 / 俯仰（`convertToAngular × 0.125`）；
  - 写进结构实体的 `yaw` / `pitch` 字段；
  - 运行中靠 `lazyTick` 定期 `sendData()` 同步。
- 结构实体 `PitchOrientedContraptionEntity extends OrientedContraptionEntity`：
  - 存控制器坐标（`ControllerRelative`）；
  - 每 tick `getController()`：控制器区块已加载但找不到控制器就在服务端 `disassemble()`；找到了就 `controller.attach(this)`；
  - 自己重写 `applyRotation` / `reverseRotation` / `getRotationState`（自定义转角交给 Create 碰撞）。
- 组装：
  - 用**红石**上升沿装、下降沿拆；
  - `AssemblyException` 存为 `lastException`，`sendData()` 同步，戴护目镜看到原因；
  - 拆回前把角度归零，再 `disassemble()`。
- 应力：按结构重量（`getWeightForStress`）。

## 3 Create 机械轴承（0.5.1 javap）
- `MechanicalBearingBlock.use`：
  - 先 `player.mayBuild()`，否则 FAIL；
  - 潜行时不处理；
  - 空手才动作。
- 右键**只置** `assembleNextTick`，真正的组装在方块实体自己的 tick 里做。
- `MechanicalBearingBlockEntity implements IDisplayAssemblyExceptions`：失败存 `lastException`；客户端包里 `AssemblyException.write/read` 同步；护目镜 `addExceptionToTooltip` 显示。

## 4 对照扁平吊机
| 方面 | 成熟做法 | 扁平吊机 | 结论 |
|---|---|---|---|
| tick 源 | 控制器方块实体每 tick 摆结构实体 | 回转座每 tick 走伺服 → 运动学 → `setPose` | 同一模式，成立 |
| 结构实体认控制器 | 存控制器坐标，自己 tick 里找、`attach`；找不到就拆回 | 存 `CraneRigOwner`，`claimOwner` → `bind`；孤儿拆回 | 同一模式，成立 |
| 自定义转动 + 碰撞 | 重写 `applyRotation` / `reverseRotation` / `getRotationState` | RIG-0 四元数，同样重写三者 | 同一模式，成立（实机待验碰撞） |
| 一台多关节 | CBC 只有一个实体两轴；没有现成的多实体链 | 一个回转座摆多个部件实体（运动学） | 扩展：每个部件都按上面的模式摆，额外风险在部件之间的姿态一致（RIG-0 / RIG-2 已测） |
| 组装触发 | 轴承：空手右键、下一 tick 装；CBC：红石 | 原来在 `use()` 里当场装 | **已改成轴承的做法** |
| 失败提示 | `lastException` + 护目镜（Create 玩家熟悉） | 原来只有快捷栏上方一闪 | **已改**：聊天栏 + `lastException` 护目镜 |
| 建造权限 | `mayBuild()` 检查 | 没有 | **已加** |
| 客户端平滑 | 乘 `ServerSpeedProvider` + `clientDiff/3` | 同一伺服、只在新包时纠正（TK-005） | 保留我们的：这是目标位伺服，Create 那套用在目标位上会过冲来回抖（TK-005 无效试法 6） |
| 同步 | `lazyTick` 定期 `sendData` | 命令、动中每 40 tick、停下、组装、拆回 | 相当 |
| 外观 | 轴承 / 炮座的正面一目了然 | 原来借用 `ordinance_tel` 的 TAOV 天线模型，看不出正面 | **已改**：Create 轴承外观，圆盘面 = 正面 |

## 5 结论
- 扁平吊机的骨架（控制器方块实体 + 自摆的结构实体 + 自定义转角碰撞 + 控制器丢失时拆回）就是 CBC 炮座和 Create 轴承在用的做法。多关节只是把同一套做法用到多个部件上。
- 用户这次"右键没反应"更像交互和外观的问题，不是架构问题。已照成熟做法修了：轴承外观、下一 tick 组装、护目镜显示失败原因、`mayBuild`、聊天提示。
- 以后可选：
  - 像 CBC 那样加红石组装（车辆上不方便右键时有用）；
  - 应力按结构重量算（CBC 做法；用户要求"别太大"，现为轴承默认 4 SU/RPM）。
