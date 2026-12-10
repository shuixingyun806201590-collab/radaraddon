# R1 二次返修：驻留权威、等待唤醒与容量拒绝

此处是 D 正式驳回后的执行者证据。历史 [D 独立复审](../independent-recheck-D.md)及其原始失败保持不变；正式复审结论由独立审查者另写。当前旧候选为 `5642f0eb0d6e724a75f12bb395092e30c7967289`，生产与 C 相同。

## R1b：视距外仍保留来源优先级

驻留的 server20 粗页不会因相机暂时在绘制半径外失去数据权威。`allowsFine` 无条件核对驻留父页的相同 chunk 来源/revision；实际撤掉细页所用的 `committedReplacement` 仍要求父页当前在绘制范围内，两个条件的用途没有混为一谈。

同一份 `BoundaryWakeChecks` 在旧 D 编译成功，然后于 `x=-2049 → -2047` 场景实际失败：DH9000 被准入，回到绘制范围后 owners=12，fine 不能替代 server20。返修后 DH9000 与 server19 均被拒绝，owners=8；真正较新的 server21 可以准入，owners=12 且 proof 有效。见 [旧范围失败](counterexamples/old-range.log)、[新范围及唤醒](lifecycle/boundary-wake.log)。

## R1c：所有唤醒入口保留 GPU-only 等待项

相机组变化、外部覆盖变化、其他细组提交后释放容量、真实父页提交，统一通过 `wakeWaiting`；有效条件为仍有 CPU 成员或仍有 LIVE。未满足替代条件的旧 VBO 保留，任务在后续父页完成后继续推进。

同一份正向测试分别通过三个真实入口：无关外部 coverage、相机移动、另一组真实两部分几何缩为单部分。新版本均在没有新网络包的情况下完成父层接替；旧 D 三路均编译成功后在行为断言上失败。见 [coverage](counterexamples/old-coverage.log)、[move](counterexamples/old-move.log)、[shrink](counterexamples/old-shrink.log)。

## R1d：新粗数据已接受，细 CPU 拒绝不能保留过期遮盖

独立定向检查复现了另一路真实生命周期缺陷：451 个合法 8192-span 容量样本使细 CPU 实际求和为 67,046,048 B，新远端样本再增加 142,848 B 而超过 64 MiB。coarse 先接受 server20，fine 拒绝较大样本却保留 server19；父页实际提交后 owners=12，旧 fine 无 DIRTY/WAITING，持续遮住新父。原始[探针](pressure-original/AuthorityPressureCheck.java)、[新鲜旧生产编译](pressure-original/fresh-production-compile.log)与[行为失败](pressure-original/fresh-production-check.log)保持原样；这组旧生产是 R1b/c 已修而 R1d 未修的本地冻结输入，不能冒称 D。

修复限定在 `store` 的容量拒绝分支：当新 coarse 已接受且存在旧 CPU 样本，移除旧 CPU/AUTHORITATIVE、扣除准确字节并标脏该组。旧 LIVE 不直接删除；原完整父层替代门闩负责其安全退场。这样既不会继续重建过期细节，也不会把“CPU 已有新父”冒充已完成上传。

正向测试使用 229 个合法容量样本、每个实际使用全部 512 个长材质描述，避免无关复杂几何消耗。这是数据结构/模型边界夹具，不是从真实游戏采集的地形，没有篡改容量或字节计数。四例为 server19→server20、DH9000→server20，以及两种来源的新父上传失败。正常提交后在实际 tick/上传通道自动完成，owners=8，无新数据包；上传失败仍保留旧 LIVE；实际字节计数与求和从 67,100,968 B 降至 67,095,168 B。

同一份 `AuthorityPressureRegression` 在冻结 D 上[编译成功](pressure-D/compile.log)，[server](pressure-D/old-D-server.log) / [DH](pressure-D/old-D-dh.log) 两例均在运行 8 秒后真实失败；当前生产[四例 46 断言通过](lifecycle/authority-pressure.log)。没有因修复去改旧候选或放宽旧断言。

## 定向验证

- [最终新鲜编译](lifecycle/compile.log)、原 [lifecycle 26](lifecycle/lifecycle.log)、原 [retirement 1047](lifecycle/retirement.log)、新增 [boundary/wake 28](lifecycle/boundary-wake.log)、[capacity 46](lifecycle/authority-pressure.log) 均通过。计数包含 fixture 与逐项断言，不是同等数量的独立游戏场景。
- [旧 D 编译](counterexamples/old-compile.log)为 0；上述四路运行分别为 1，失败均为真实行为断言，不是接口不兼容。
- 独立主审原 [RangeAuthorityRegression](review-probes/RangeAuthorityRegression.java) 和 [WaitingWakeCheck](review-probes/WaitingWakeCheck.java) 未改内容；在当前生产类上[编译](counterexamples/current-review-probes-compile.log)并运行均为 0，见 [range](counterexamples/current-RangeAuthorityRegression.log) / [wake](counterexamples/current-WaitingWakeCheck.log)。
- 两个改动生产文件对实际官方 MC 客户端 classpath 的[编译](official-client-compile/compile.log)为 0；依赖使用先前 R4 完整模块的编译输出，完整命令另存。没有把 lifecycle 的 GL/网络/模型边界夹具当完整游戏。

## 身份与边界

原 `r1/`、根 `render-production-files.json` 和 `tint-*` 保留 C/D 当时身份与输出；本轮最终身份另列，不覆盖旧清单。`raw-origins.json` 记录本轮原始日志出处和复制后校验。

此次限定在细/粗驻留交接。城市、取色、协议、shader 未因此修改，不重复无变化的大规模渲染/城市验证。完整 Forge、BSL、游戏截图和 DH 同画质性能仍未验。
