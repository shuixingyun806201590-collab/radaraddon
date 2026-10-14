# 气动返修：GPT 静态审查与探针修复

- 日期：2026-10-13；生产返修基线 `228f83e`，交接基线 `c36dbaf`。
- Owner：GPT。用户最新指令为“剩下的你帮他改了吧，修好就上传”；继承仅看代码、不运行验证的要求。
- 范围：修复第三轮发现的 T1/T2；修改 `tools/ai/probe_flight_kernel.py` 与相关交接记录。本轮未修改游戏生产逻辑。
- 状态：S1/S2生产源码静态通过；T1/T2探针源码已补齐。仅静态检查，不声称新探针通过或游戏行为已验证。
- [第二轮历史](../evidence/2026-10-13-aero-review/round2/round2-task.txt)；[AGM总卡](2026-10-13-agm-complete-grok.md)。

## S1 / S2：已关闭的源码问题

- `WorldShipRayClip.java` 使用 `getStates().maybeHas(WorldShipRayClip::paletteHasFluid)`，谓词读取方块流体状态，包含水方块及含水方块；无法确定时继续逐格路径。原不存在的 `getFluids` 调用已移除。
- `RadarSeaMask.java` 使用 `chunk.getHeight(...) + 1`，恢复原 Level.getHeight 语义；服务器只读 getChunkNow，缺列回声明海平面。此次生产 diff 未发现新的阻塞问题。

## T1：角度契约与拒绝状态

- 原探针把相对速度与 LOS 的夹角传入 AamRecover；生产 MissileGuidanceSystem/LivingAamGuidance 使用导弹自身速度与 LOS 的夹角。横向运动目标下二者不同。
- 已分开 `relativeOpening` 与 `losAspect`：AGM SurfacePass 及远离判定保留相对速度语义；AAM/SAM 恢复判定传入弹速对 LOS 的真实角度。
- 为当前玩家中程 AAM/SAM 样本锁存拒绝状态，拒绝后不再逐 tick 自动恢复；直飞正例同步采用锁存。生产 AI IR_FOX2 有明确例外，本矩阵不代表该分支。

## T2：回转必须看全过程

- 原探针仅根据最终接触角及分离/接触两个端点的航向差，漏计先掉头、后正向接触。
- 已从首次接近的最近点记录历史，持续跨越确认分离和再接近：最大真实 LOS 角、是否曾位于后半球、逐 tick 累积航向路程、展开后的最大航向偏移。确认分离后不会在第二次接近时重置历史。
- 保留二次接触总数，再输出后半球历史和大回转类别；类别不能冲抵总数。恢复原建议 AAM/SAM 各最多 2/12 的总接触门槛，不把“最终从前面撞上”当作豁免。
- 规避前首次接触即停飞、AGM 关闭过靶门对照等原修复保留。该简化二维探针不等同于游戏碰撞/入口验证。

## 本轮交付与后续

- 按用户要求未执行探针、回归、构建、游戏或性能验证；无新结果数字。新门槛是否通过未知；若后续执行失败，保留失败并调查，不放宽口径或反向调生产参数迁就样本。
- 旧报告“8次前向接触不属于2/12门槛”不能作为验收结论，旧数字只表示旧探针输出。
- 上传源码及记录，不打包或部署 jar。运行包未更新，本轮无需重启或重新入库。
- A11运行时迁移仍未交付；本轮 T1/T2 修复不代表 AGM 总卡全完成。后续由用户决定何时继续验证和迁移。

## 2026-10-14 GPT 接手登记

- 用户将 `missile-aero-grok / missile-aero-gpt-review` 返修交回 GPT；负责气动审查与剩余返修收尾。接手读取基线为 `D:/5` HEAD `ba077fc`，工作区存在其他会话未提交改动，不据此整体提交或打包。
- 核对旧卡：S1/S2 为历史静态通过，T1/T2 对应 `07d29fe`；当前探针仍保留 AAM/SAM 二次接触各最多 2/12 门槛。不能把旧卡的 changes requested 直接解释成全部气动实现未修。
- 必须同时对照 [新机动返修 F2/F3](2026-10-14-missile-authority-ir-rework.md)：kind3 六自由度横向响应/速度损失与旧实体 AAM/SAM 单位、可用过载和过靶恢复分别核验，不能混用结果。F4 航弹分类与 A11 Runtime 迁移分别保留原范围。
- 红外 HUD、捕获、网络包和发射事务已交给另一接手方，本任务不修改该批文件。气动相关候选范围：`FlightKernelWork`、`FlightPublisher`、`MissileFlightProfiles`、`SurfacePass`、`AamRecover` 与 `probe_flight_kernel.py`；实际修改前核对新任务占用和最新差异。
- 下一步证据顺序：核对生产调用与探针一致性，再按当前有效执行约定补缺失验证；失败不得放宽断言、调低全局机动或改伤害/引信来通过。
- 本轮完成接手与任务关系核对；未修改游戏源码、未执行新探针、未构建/部署，未给出新的性能或游戏放行结论。旧“仅静态、不运行”记录与新卡要求运行生产测试存在执行约定差异，执行前明确当前范围，不能把历史限制默默当成已经解除。

## 2026-10-14 发卡与基线实测（接续上节）

用户要求开始并发卡，已在 [原 Grok 卡](2026-10-13-missile-aero-grok.md) 发布可执行返修范围、步骤、命令和证据要求。本轮已执行隔离测试，取代上节“尚未执行”的状态。

- 基线 `ba077fc7a3db974f3373b5d65c849ad30c44b205`，未修改游戏生产源码。
- `python tools/ai/probe_flight_kernel.py --jdk "C:/Program Files/BellSoft/LibericaJDK-17"`：退出码 1，唯一失败为 AAM/SAM 二次接触门槛。AAM 4/12（4 次 large turn），SAM 0/12；AGM 二次接触零、能量与其他探针检查通过。为保留完整输出原样重跑一次，结果一致。
- `python tools/ai/test_munition_kernel.py --jdk "C:/Program Files/BellSoft/LibericaJDK-17"`：退出码 0，73841 checks 通过。这不是 kind3 F2 全矩阵或游戏性能验收。
- 完整原始输出：本地 `build/reports/aero-review-20261014/probe_flight_kernel.py.log` 与 `test_munition_kernel.py.log`；不上传构建目录和日志。生产内核 SHA256 `b7d8ed75df5fc758cd1cb98027366cc72015f6a609653c661f3787ccd01492fd`。
- 结论：**changes requested**，先查 AAM 4 条二次接触的全过程及其生产对应性，不能通过放宽 2/12 或普遍削弱机动通过。尚未编译、构建候选或部署；红外发射链仍归独立任务。
