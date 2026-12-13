# TURRET-WEAPONS HMG / RCWS 返修独立复审

- 审查者：`/root/review_hmg_rcws`，本轮新会话，未参与生产实现。
- 审查日期：2026-12-13（UTC+8）。
- 对象：首轮审查第 2 项旧 HMG 座椅清理竞争，第 3 项 RCWS 相同 local 跨宿主查询分组。
- 本地来源：`/workspace/scratch/b77c4cd2036e/radaraddon-turret-weapons-20261213` 的最新工作树；独立副本位于本报告目录。未改原树。
- Root 已通报候选提交 `99244a52c0e053709233e7a26aacaab5f2df0308`、tree `d4d200044b6a806cef3d5314ec8502db7b5b7195`；本报告记录被审字节，最终远端提交一致性已由 root 的完整 blob 核验确认，见 candidate-readback.json。

## 结论

**这两项返修通过。** 已亲读生产调用链及测试断言，并在独立副本亲自运行；没有发现本次返修范围的新阻断。源码与定向测试结论不替代 Minecraft / Forge / Create / TAOV / CBC / VS 实机、多人与真实 GUI 验收。

## 1 旧 HMG 座椅清理竞争

`BreadHmgSeatEntity.java:46–54` 清理空座位时，先按 gun 当前 operator UUID 找到玩家，再验证其实际 vehicle 为未移除的 HMG seat 且 `seat.weapon() == block`。只在不存在这个当前合法占用关系时清 operator 和 trigger；旧空 seat 仍会自行 discard。比较的是实际 BE 对象，不能凭相同 local 或旧坐标保留另一挺枪的控制权。

已核对 `BreadHmgControl.mount` 先成功加入 seat、成功 riding 后才设置 operator，以及 `trigger` 根据当前实际 seat 和 gun operator 授权的路径。该修复没有改写弹药、射速、装填或网络字段。

独立运行 `hmg/run_behavior.py`：**175 条断言通过**，其中新增换座场景 **28 条**，覆盖世界枪 / 捕获枪 × 同一玩家 / 不同玩家四组合。每组合实际调用生产 `mount`、`trigger`、seat `tick`，验证旧 seat 清理不撤销新操作者和扳机，新 seat 仍能继续控制，最后一个 seat 正常离开仍清 operator/trigger。

首轮候选 `9cbde1855dd2cdbb6f7dd955442f375d5f6edfae` 的完整旧 seat，Git blob `0a9b3255b771a2e4863d12a3d5887182b6750ec3`，先编译退出 0，再按预期在 `old empty seat cannot clear a newly mounted seat's operator` 断言失败。三份初始旧源的 fire/frame/save 反例也全部先编译成功再按预期失败。未删改或放宽旧断言。

## 2 RCWS 完整来源身份分组

`RcwsStationKey` 使用完整 `UUID + long position` record；世界枪对应 null UUID 与真实 block pos，捕获枪由 `RcwsStationBlockEntity.roundSource()` 取当前真实 mount 的实体 UUID 和 local。`fireGun` 将该完整键传入 `RcwsRoundService.launch`，`RcwsRoundSim.stationBoxes` 用 `round.sourceKey` 合并查询盒，真实 `RcwsRoundService.tickDim` 的缓存和 lookup 也都使用同一完整键。服务按 dimension 分批，不会跨维度混组。

旧 `RcwsRound` 无 key / long key 构造，以及 `RcwsRoundService.launch` 无 key / long key 重载保留；旧 long 字段保留为 position，旧世界调用映射为 `RcwsStationKey(null, position)`。不是将 UUID 压成可能碰撞的整数。没有改包字段、弹道积分或碰撞处理。

独立运行 `hmg/run_round_grouping.py`：**34 条断言通过**。执行完整 `RcwsStationKey`、`RcwsRound`、`RcwsRoundSim`、`RcwsBallistics` 四个生产类，以及原文提取的 BE `roundSource`。覆盖不同宿主相同 local、同一宿主同 / 不同 local、世界块与捕获块相同 packed pos、刻意碰撞的 UUID hash、long/default 构造兼容。两段相距 10 km 的 30 m 弹道各自得到 **32 m × 2 m** 查询盒。

初始基线 `863789e6b86a354ce432184222c224ae12f94d29` 的完整旧 `RcwsRoundSim`，Git blob `08989f19ef6abb0f0c44e6df6556bff2d3742771`，先编译退出 0，再按预期失败，打印单个 **10032 m × 10002 m** 并集盒。该证据证明分组缺陷及修复，不是服务器耗时或 FPS 实测。

## 已审生产字节

完整 25 文件 SHA-256 / Git blob 清单在 `hmg-rcws-source-manifest.json`。本次关键文件如下（前缀 `src/main/java/com/yourname/radaraddon/`）：

| 文件 | Git blob SHA |
| --- | --- |
| `bread/entity/BreadHmgSeatEntity.java` | `cd044af85992a4cfb8da2b0c202b0a69374eb8a3` |
| `rcws/RcwsStationKey.java` | `4cb8515067fa106086045d140c229dbac689581d` |
| `rcws/RcwsRound.java` | `1711be79c0e3c5e6a38c6a5e6a318fc8fa0469ef` |
| `rcws/RcwsRoundSim.java` | `ff4ae5dae4865464b3be7bd8e6c35c014044d94a` |
| `rcws/RcwsRoundService.java` | `3737f343cb523519953ab69c18d76bbc7e18146c` |
| `rcws/RcwsStationBlockEntity.java` | `a7bbc032214c5122e93fcd896b802673a1f4589f` |

## 证据及边界

归档的独立执行日志位于本目录 `hmg/`，包括 `behavior-result.json`、`grouping-result.json`、修后与旧源的编译 / 行为日志。两个 runner 返回 0，源文件执行前后 hash 未变。

HMG 引擎、Create 生命周期和 CBC 接纳使用明确声明的 facades；RCWS 测试只把 packed position 与外部 `ContraptionWeapons.byBE` 查询作为 fixture。`RcwsRoundService` 在本子审中做生产源码链路审查，没有执行其完整真实 ServerLevel 生物查询；完整 API 编译与其他三项返修由 root / 其他独立子审负责。没有为无变化的模型重新运行模型测试，也未重跑不相关 APS / AI / UR77 套件。
