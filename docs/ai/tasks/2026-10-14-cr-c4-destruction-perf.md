# C4 破坏服务：性能、存档体积、齐射一致性、真 Service 测试

- 类型：**代码**（实测交 [G3](2026-10-14-cr-g3-destruction-runtime.md)）｜优先：中高｜owner：待指定｜reviewer：GPT 或 Claude
- 基线：main `b69fbb0`；**先合 PR #1**（`claude/audit-fixes-1` 已含：单任务异常隔离、未知 schema 原样回存、射线按能量上界截止、无包围盒船超时）
- 相关：[weapon-destruction](2026-10-13-weapon-destruction.md)、[grok-test](2026-10-13-weapon-destruction-grok-test.md)

## 问题
1. **射线数固定 1536**（`WarheadDestructionProfile.java:13`）：威力 2、半径 3.2 的子弹药也打 1536 条；威力 10 滑翔弹约 2.5–4 万次访问，一枚吃满单 tick 全局 32768 预算。
2. **每次 setBlock 扫全部任务**（`WeaponDestructionService.java:302` `blockChanged`）：遍历所有任务所有域并 new `DamageCellRef`；火焰接触任务常驻，“无任务不分配”很少生效；本服务自己的 `destroyBlock` 又触发扫描。`dimension()`（`:178`）每次新格子解析 ResourceLocation。
3. **存档体积无上限**（`DestructionJob.java:148`）：每格存字符串维度、完整方块状态、碰撞盒 6 个带键 double；一个滑翔弹任务约 0.5MB，殉爆半径 48 数万格；completed 8192 个 UUID 各一个 compound；每步 setDirty，自动保存在主线程整表写出。
4. **同点多发齐射结果依赖调度**：同维度最多 8 个任务在任一提交前快照同一区域，A 拆的格在 B 里变 stale 被丢弃，B 也打不到更深。8 发同点 ≠ 8 发依次。
5. **测试只覆盖数学与 DDA**：`tools/ai/test_weapon_destruction.py` 用假 Service（只重写 sample/commit/filterEvents），调度、预算、pendingContacts、blockChanged、shipGone、Service 存读档、completed 去重、CBC 结算都没执行。3093 条中 3072 条是 `:109` 的射线方向自检。系数 10→20 只是对齐假世界硬度 1，不是平衡标定。

## 本轮只做
1. 射线数 `clamp(偶数(k·4πr²),128,1536)`；总剂量已按射线数归一，验证结果分布不变。
2. 每维度 `Long2Object(pos→cells)` 索引在 sample 时登记、任务结束移除；域内缓存 ServerLevel 引用。
3. 存档：射线阶段快照不持久化（读档后重算射线阶段），只存请求 + 射线后的提交表（pos `long[]`、剂量 `float[]`、游标）；completed 改 `long[]`；积压超阈值时降射线数而非无限排队。schema 升 2，旧 1 可读。
4. 包围盒重叠的任务按到达顺序串行（后者等前者提交后再开始射线阶段）。
5. 测试：把调度器抽成不依赖 MC 的纯类，或编译真实 Service 只替换 VsPhysics/CBC/EventBus 接口；补齐 PR #1 五项修复与上面 1–4 的用例。报告改为“场景数 + 覆盖的生产类”。

## 验收
- 改前/改后同场景剂量分布与弹坑统计一致（给数值比）；新增用例全过、不放宽旧断言。
- schema 1 旧档读入后能续跑；本机编译通过。游戏内交 G3。

## 结果（2026-10-14，`cr-c4-destruction-perf`）
- 射线：`he(2)=128`，`he(10)=1536`。128 与 1536 的总剂量比落在 0.75–1.25。旧墙面、远船坞、旋转、硬度断言未放宽。
- `blockChanged` 走每维度格子索引；域缓存 `ServerLevel`。schema 2 只存请求和提交表（位置 `long[]`、剂量 float bits、游标、方块状态），completed 为 `long[]`。schema 1 仍按旧快照续跑。未知 schema 原样回存。积压每 8 个任务把射线数减半，下限 128。重叠任务按到达顺序等前一个**完成并离队**后再跑（不是“开始射线”）。无包围盒的船等满 200 次后移出。单任务异常只丢掉该任务。

## 审查返修（2026-10-15，合并前）
- 接触任务连同格子一起写入 schema 2；读档后剂量还在，不会变成威力 1 空爆炸。
- 提交表逐格保存 `committed`/`stale`；插件剔掉但排在游标后面的格子读档后仍跳过。
- `ServerStoppedEvent` 清空静态 `INDEX`，避免单机换存档后旧格子和服务对象留在内存。
- 任务异常：`catch (Exception)` 打堆栈；接触任务移出 `pendingContacts`；不吞 `Error`。删除生产未用的 `DestructionSchedule.guard`。
- 测试补：schema 1 快照续跑、弹坑（dose≥1：1536 射线 1637 格 / 128 射线 551 格）、格子索引、异常隔离。排队用两个真实 `DestructionJob` 测 `heldBack`：前一个还在队里（哪怕已开始射线）后一个等；离队后才跑。代码审查通过（代码层）。合整合线仍等 PL-001 #3 打船实测。
- 不合 `integrate-20261014`；`WeaponDestructionService`/`DestructionJob` 与整合包冲突仍须手工解，保留本分支按时间等待无包围盒船的那套。游戏内仍交 G3，运行待验。jar `8E393EE9…` 57789810，协议仍本分支基线。未覆盖三包（现跑整合 356）。
