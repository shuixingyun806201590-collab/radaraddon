# C4 合并前返修复审（`cr-c4-destruction-perf@93fb45e`）

- 审查：Claude Opus 5.5 / 高｜日期 2026-10-15｜结论：**通过（代码层）**；合并时机仍按 [PL-001](../plans/PL-001-review-20261015.md) #8：等 #3 打船实测有结论后再合整合线
- 复跑：`python tools/ai/test_weapon_destruction.py` → PASS，checks=3155，crater1536=1637 / crater128=551（与执行者报告一致）

## 逐项

| 返修项 | 结论 | 依据 |
|---|---|---|
| 接触任务剂量读档保留 | 通过 | `save()` 对 `contact` 用 `cells` 作表写 schema 2；读档后 `commits` 含该格，`service.load` 重新登记 `pendingContacts`。读档后表里不会混入剂量 <1 的格：接触入口 `damageCell` 拒收 `amount<1`，且 `commit()` 对 `dose<1` 直接跳过 |
| 逐格 `committed`/`stale` | 通过 | 新数组仅在长度等于 `pos` 时生效，旧 schema 2 存档回落到 `i<commit`，兼容 |
| 停服清 `INDEX` | 通过 | `ServerStoppedEvent` 里 `INDEX.clear()` |
| 异常不吞、移出接触表 | 通过 | `catch(Exception)` + 带堆栈日志；`INDEX.drop` 同时移出队列与 `pendingContacts`；`Error` 不再被吞 |
| 删 `guard` | 通过 | 生产无调用 |

## 非阻塞意见
- `heldBack` 改成调用 `waitForEarlierOverlap(false, true, overlap)`，前两个参数写死，**行为与改前完全相同**；新增的"排队等到完成"三条断言只测了这个纯函数，没测服务里的排队。不算缺陷（原逻辑本来就是等前一个离队），但这条测试不能当作"排队已验证"的证据。合并时可内联回原写法或改成真测队列，二选一。
- 读档恢复的格子 `hardness=0`、`shape` 为空（既有行为，`commit` 不用这两项），记录备查。


## 后续（同日，执行者）

已按上面二选一改成真测：`DestructionJob.heldBack` 用双任务队列测「前一个还在队里则后一个等，离队后才跑」。替身 3156 项。合整合线仍等 #3。

## 合并须知

- 与 `integrate-20261014` 冲突 4 个文件：`DestructionJob.java`、`WeaponDestructionService.java`、`test_weapon_destruction.py`、`AGENTS_HANDOFF.md`。
- 整合线一侧的必保留项：整格命中（剂量与衰减都按整格，见 [TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)）、`DestructionTrace` 每次爆炸一行、`refusal()` 限频守卫、`job.broken/shipBroken/filtered/droppedShips` 计数。两边测试合并后须同时通过（整合线 3142 项 + 本分支 3155 项的并集）。
