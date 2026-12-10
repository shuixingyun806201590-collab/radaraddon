# FarMesh V2：E / F 正式独立定向复审

正式主审：GPT `/root/v2_independent_review`；只读 R1d 子审：`r1d_review`；日期：2026-12-10。审查者未参与生产实现，未修改生产代码或项目测试，未推送、合并或部署。本轮由主审直接核远端、重新编译当前生产模块、亲跑旧 D 反例及新 F 正向测试；子审独立复核容量及来源控制流、另跑旧 D 两种来源反例。

## 结论：通过，允许已审源码集成

**允许将交付 F `f6790ea692fe10569ec2906fac4b75883f654e2f` 中已经审查的源码集成至本轮核验的 `integrate-20261014@46068567dff2feaa89b531ae1cfbf71cabaa4a99`。** 其生产和工具完整子树与源码 E `28dc7dcbabeb24fb8d553169d224b9f3785ebc2b` 相同。R1b、R1c、R1d 均在所述范围内关闭；本轮未发现剩余源码集成阻断。

本结论是**源码审查通过**。固定验收 1–6 仍为部分完成，7 未完成实机对照；完整 Forge reobf/seal、可部署 jar、部署、用户城镇/森林画面、BSL、Create/VS/多人场景及 DH 同画质性能均未由本轮验证。不得把此结论写成用户最终画质、可见距离或性能目标全部达成。

本轮只覆盖准确 F 及下述增量。在合线前目标若推进，须重新核合并树与语义兼容；如果只是补入本审查报告和原始证据，执行者仍须确认后续提交只改文档/证据、被审 `src` / `tools` 子树不变。B 与 D 的驳回历史及失败原文保持不变，见 [B 首审](independent-review.md)、[D 复审](independent-recheck-D.md)。

## 1 远端身份与完整增量核验

主审直接读取 GitHub ref、Git commit/tree、PR、D→E 与 E→F compare。累计交付已超过 GitHub compare 的 300 文件返回边界，本轮没有把截断的全量 compare 当完整文件清单。

方法是：以此前独立核验的 D 297 文件为起点，直接比较 D/F 两棵 Git tree，跳过 SHA 相同的子树，逐个读取变化目录。实际遍历 **29 个变化目录**、发现 **100 个变化文件**，与 D→E / E→F 增量 compare 的并集完全一致，无额外路径、无删除。由此得到 **388 个累计交付文件**，再逐一计算本地 Git blob 与远端比对，**388 / 388 相同**。收尾还独立重算全部 **121 个生产/工具文件**，仍无变化。

| 项目 | 主审亲核结果 |
|---|---|
| 整合目标 | `46068567dff2feaa89b531ae1cfbf71cabaa4a99`；开始与收尾读取均未推进 |
| E | `28dc7dcbabeb24fb8d553169d224b9f3785ebc2b`；唯一 parent 为 D `5642f0eb0d6e724a75f12bb395092e30c7967289`；tree `cdcc2d45c9bace82762162c3ca9aa5fce549634a` |
| F | `f6790ea692fe10569ec2906fac4b75883f654e2f`；唯一 parent 为 E；tree `017805f5d89f01784ec095d016670a8661a6518f` |
| D→E | ahead 1 / behind 0；100 文件，无删除；生产仅 Client / Coarse 两文件，工具仅 runner 修改及两个新增测试 |
| E→F | ahead 1 / behind 0；仅 3 个文档变化，无生产/工具变化 |
| E / F 完整 src 子树 | 都为 `dab743493dc4a7dbf45924a820181678f2790549` |
| E / F 完整 tools 子树 | 都为 `0a8dff11131756555a54c39828656ffdbfe1ca20` |
| 累计交付身份 | 388 文件全匹配；生产 69、工具/测试 52，其余为文档和证据 |
| 任务卡 | F blob `a8f4a14a98127c70c55411bde2a47986058f0155`；§4 七项与 D 逐字相同，B/D 审查历史保留 |
| PR #30 | 收尾仍指向 F / target；open、draft、未 merged、`mergeable=true / mergeable_state=clean` |

真实 GitHub 测试合并对象为 **`7f7c9798d53474629ec5ce449b91c53a9ab4914e`**，两个 parent 是 **target 与 F**，完整 tree **等于 F 的 `017805f5…`**。结合已核 A/B/C/D/E/F 唯一父链和 target 未推进，当前试合并内容与被审 F 等价。主审没有在本地稀疏快照上伪造 `git merge-tree`；该远端完整树证据也没有被当作行为通过的替代物。

证据：[远端身份/compare/直接树差异](independent-recheck-F/remote-F.json)、[388 文件匹配](independent-recheck-F/local-remote-F.json)、[收尾 121 个代码/工具匹配](independent-recheck-F/final-code-identity.json)、[任务卡与固定七项](independent-recheck-F/task-F.json)、[收尾 ref/PR](independent-recheck-F/end-remote-F.json)。

## 2 实际生产差异与修复判断

### R1b：关闭范围准入绕过

`DhGroundObjectCoarse.allowsFine` 现在对仍驻留的同一 chunk 粗 LIVE 无条件核对 candidate proof，不再用当前 draw radius 豁免该身份。`DhGroundObjectClient.canRetire` 的新增细成员准入与末次上传检查仍经过它。实际退掉可见旧 fine 所用的 `committedReplacement` 保留 in-range 限制，不能用范围外父页冒充当前可画的替代。

主审对同一 `BoundaryWakeChecks` 先在冻结 D 上编译成功，再运行得到真实失败：范围外 DH9000 实际准入，移回两格后 owners=12、不能替 server20。F 上 DH9000 和 server19 均被拒绝，保留 server20 coarse owners=8；真正更新的 server21 仍能准入，owners=12 且 proof 成立。原独立 `RangeAuthorityRegression` 内容未改，主审在 F 新编译 classes 上也实际运行 exit 0。

这修复的是驻留来源/修订在相机往返时被绕过的问题；没有取消范围清理，没有把外部 DH 数据库命中当 GPU 覆盖证明。

### R1c：关闭 LIVE-only 等待项丢失

相机组变化、外部 coverage 变化、其他细组真实提交后缩小、父页实际提交，四个唤醒触发统一调用 `wakeWaiting`。它保留有 CPU 成员或仍有 LIVE 的有效组，将其放入 DIRTY 后清空旧等待集合；没有新线程、无界队列或网格副本。

主审将同一新测试分别对冻结 D 跑 coverage / move / shrink，三路都编译成功后在“必须调度仅有 GPU 的待办”断言失败。F 的三路均保留旧细 VBO、等真实父提交后通过正常 tick 和每轮四个共享 upload slots 自动完成，最终 owners=8，**没有再送网络包**。shrink 场景确实把另一组两部分几何缩为较小一部分，而非只改容量计数。原独立 `WaitingWakeCheck` 在 F 上也 exit 0。

`changed` 仍更新 group version，`clearData` / generation 和范围清理保留原行为；无 CPU、无 LIVE 的过期待办不会被重新创建。原 26 / 1047 测试同时重新通过。

### R1d：关闭“coarse 接受新版本、fine CPU 拒绝后仍保留过期遮盖”

修复只发生在 `Client.store` 的无可淘汰 victim 分支，且条件必须同时满足 `coarseAccepted && old != null`。此时移除旧 fine CPU 和对应 AUTHORITATIVE 标记，准确减去 `replacedBytes`，再 `changed(group)`。如果 coarse 没接受新结果，则不会借这个分支丢掉最后的细 CPU 真值。

旧 GPU LIVE 没有在 store 中删除。`changed` 会使旧 worker/ready/staging 的版本过期；新的空/部分 fine 候选仍须逐个旧成员通过实际已提交、范围内、来源/修订足够的父 proof 才能退场。父上传失败不发布 proof，旧 VBO 保留。父真正提交后，统一唤醒入口使该组完成，而不是一直让旧 CPU 被当作当前候选重建。

主审新跑 `AuthorityPressureRegression` 四例，包括 server19→server20、DH9000→server20，以及两种旧来源下新父上传失败，全部通过。主审另外把**同一份**新测试对冻结 D 编译运行 server 路，子审独立对 D 跑 server / DH 两路，均在实际 tick/upload 推进 8 秒后失败：旧 fine 仍在、owners=12、proof 不成立、DIRTY/WAITING 都 false。这是行为失败，不是新旧接口或编译不兼容。

容量测试没有注入字节计数或改 64 MiB 常量：229 个合法数据夹具中，每块 512 个长材质描述都被真实 span 引用，生产 `estimatedBytes()` 与实际 cache 求和一致。初始 **67,100,968 B**，当前 F 只扣旧 flat 的 **5,800 B**，降为 **67,095,168 B**。正常父提交后旧 fine 退出，owners=8；父上传失败后继续推进 120 tick，旧 fine 仍可见。

原 451×8192-span 失败也保留在 `r1bc/pressure-original`，但它是 R1b/c 已修、R1d 未修的中间本地输入，**不是 D**。上述主审/子审新跑的 D 反例才作为准确 D 对照。229 个长描述夹具是有界数据结构/模型边界，不能说成真实游戏采集地形或 GPU 性能负载。

**保留的既有失败策略：** 真正 fine 网格构建失败时，未改的 `takeCompleted` 路径仍保留最后完整 LIVE 并停止立即重试，可能等待新的内容变化或资源重置。该路径已有新 CPU/来源身份和明确失败状态；本轮关闭的是正常容量拒绝后继续把过期 CPU 当当前状态、且没有交接待办的问题。没有宣称任意网格失败都会自动退到最新 coarse，也未把未实跑的假设扩写成另一项阻断。

完整代码差异见 [D→F 生产/runner 差异](independent-recheck-F/production-runner-diff-D-to-F.txt)，R1d 独立分析见 [focused 审查](independent-recheck-F/R1d-focused-review.md)及[容量计算](independent-recheck-F/R1d-budget-calculation.json)。

## 3 独立实跑与断言完整性

| 验证 | 执行者与实际结果 | 原始证据 |
|---|---|---|
| 当前生产 lifecycle 新编译 | 主审；compile exit 0 | [编译](independent-recheck-F/current-compile.log) |
| 原 LifecycleV2Checks | 主审；26 通过 | [26](independent-recheck-F/current-lifecycle-26.log) |
| 原 RetirementV2Checks | 主审；1047 通过 | [1047](independent-recheck-F/current-retirement-1047.log) |
| 新范围与三唤醒入口 | 主审；28 通过 | [28](independent-recheck-F/current-boundary-wake-28.log) |
| 新真实 CPU 容量与父上传失败 | 主审；四例 46 通过 | [46](independent-recheck-F/current-authority-pressure-46.log) |
| 同一新测试 + 冻结 D | 主审；编译 0，range / coverage / move / shrink / pressure-server 分别行为 exit 1 | [旧编译](independent-recheck-F/main-D-compile.log)、[range](independent-recheck-F/main-D-range-failure.log)、[coverage](independent-recheck-F/main-D-coverage-failure.log)、[move](independent-recheck-F/main-D-move-failure.log)、[shrink](independent-recheck-F/main-D-shrink-failure.log)、[pressure](independent-recheck-F/main-D-pressure-server-failure.log) |
| 同一压力测试 + 冻结 D 两种来源 | 子审；编译 0，server 与 DH 各行为 exit 1；主审亲核其测试输入/控制流，并自己跑过 server 反例 | [编译](independent-recheck-F/child-D-pressure-compile.log)、[server](independent-recheck-F/child-D-pressure-server-failure.log)、[DH](independent-recheck-F/child-D-pressure-dh-failure.log) |
| D 复审原独立探针 + F | 主审；编译 0，原 range / wake 两探针 exit 0 | [编译](independent-recheck-F/main-probes-compile.log)、[range](independent-recheck-F/main-range-regression-pass.log)、[wake](independent-recheck-F/main-wake-regression-pass.log) |
| 两个生产文件对官方 MC 客户端 API | 主审；compile exit 0，依赖已记录的实际 official client classpath 与前次模块 classes | [编译](independent-recheck-F/official-client-compile.log)、[完整命令](independent-recheck-F/official-client-command.json) |

原 `LifecycleV2Checks.java` 与 `RetirementV2Checks.java` 的 D / F Git blob 分别完全相同，见 [未改旧断言](independent-recheck-F/unchanged-old-tests.json)。runner 只增加两个新测试的编译和执行，原失败出口保留。新旧对照使用同一份新源文件；没有删除旧断言、改变旧候选或把编译失败当修复前的行为失败。

1047 包含逐块/夹具重复断言，28 / 46 也包含状态及容量复核，不是相同数量的独立实机场景。测试运行实际生产 store、建网格、事务提交、proof 和 coverage；初始候选通过已有反射夹具驱动，自动恢复阶段确实走正常 worker/tick/共享上传。GL、模型、世界和网络仍是显式台架边界，不能据此报告实机 FPS、真实驱动故障或整合包画面。

## 4 沿用 D 证据的范围与固定七项

本轮生产增量只有 Client / Coarse 两文件；城市、采集、tint helper、材质解析、协议和 shader 没变。R2/R2b 的 370+18+214、旧 capture 195、R4 官方 PNG/重载 67397、palette 795、common 74+14+29、DH3.4 195 等保持 [D 独立报告](independent-recheck-D.md)中已说明的身份、结果和边界，不宣称本轮又运行了一次。没有重复无变化的全圆/GL 压力或长时 DedicatedServer。

| 固定项 | F 审查状态 | 已有证据与仍未完成项 |
|---|---|---|
| 1 未探索真实数据、已有存档/DH | 部分 | 原真实 DedicatedServer 未探索 FULL 链路 5373 spans / 321 树段、后续编辑/灯光和 R4 输出记录保留；DH3.2/3.4 为实际 API + 响应 fixture，活 DH 数据库及完整 Forge 原地补齐未验。 |
| 2 材质、群系 tint、明暗与天气/光影 | 部分 | R4 专服气候恢复和真实 PNG/重载已通过；受控非 Minecraft 整图、均色材质、近似 AO/太阳遮挡不等于用户真实城镇/森林、晴雨昼夜、BSL 最终画面。4×4 biome 采样、自定义 BlockColor、群系 blend 与完整资源链仍有边界。 |
| 3 多层覆盖、失败、淘汰与交接 | 部分；已发现源码阻断关闭 | 原 R1 及 R1b/c/d 相关反例/回归通过，无当前源码集成阻断；真实高速/落地、DH 共存整图、实际驱动和整合包恢复仍未验。 |
| 4 城市一致性、保护撤销与外部世界 | 部分 | D 已关闭 R2/R2b，本轮城市文件未改；原池依赖/持久化、局部大陆与外围规则证据沿用。真实 Forge/Create 整城施工、保护与撤销未验。 |
| 5 版本、世界/连接、取消与预算 | 部分 | 已有 codec/disk/source/Edit、真实票据归零/停服记录及本轮 CPU/GPU 交接专项有效；多玩家、Forge 事件、VS 真船未验，2+20 tick 光照复核不是任意拥塞屏障。 |
| 6 官方 API、反例、独立审查与完整构建 | 部分；源码审查通过 | E/F 准确远端、完整增量、真实合并树、同一旧失败/新通过和官方客户端编译均亲核。整包 reobf/seal 仍未完成：当前缺完整本地源树、17 项 pinned libs 和既有封存配置；无新可部署 jar、未部署。 |
| 7 DH 同画质实机性能 | 未完成实机对照 | 2048 默认细节、4096 可配置不是 4 km 全细节驻留保证；极密页退到 128 step 属容量让步，64 km 粗地形不算建筑细节距离。不得宣称快于 DH 或用户最终目标全部完成。 |

构建采用已更新的 [前提复核](build-prerequisites/README.md)：正规代理可达，不能继续笼统说网络永远不可用；实际 pinned 依赖与既有 seal 输入仍缺，本轮未重复下载 17 依赖或重跑已知无法完成的整包构建。此前大陆冷路径约 1.824 秒、稳定视角 ownership 排序和粗缓存 prune 的真实尾延迟，以及 R4 单次 copy 12.262 / 4.851 ms 的协作式预算边界，均未被本轮消除。

## 5 证据与重跑入口

35 份原始记录按字节归档，来源和 SHA256 见 [证据清单](independent-recheck-F/evidence-manifest.json)。主审当前入口为：

```sh
python tools/ai/farmesh_v2_render/run_lifecycle_checks.py --output /workspace/scratch/9486b68cb995/farmesh-v2-independent/recheck-F-lifecycle
```

该命令依次执行 26、1047、28、46 的四个套件。旧 D 反例将当前 `BoundaryWakeChecks` / `AuthorityPressureRegression` 原样编译到独立目录，以冻结 D 的生产 classes 放在依赖路径之前，再运行对应 case；完整 argv 见 [主审 D 反例命令](independent-recheck-F/main-D-commands.json)、[子审 D 两来源命令](independent-recheck-F/child-D-commands.json)。原两探针的 argv 见 [主审探针命令](independent-recheck-F/main-probes-commands.json)。全部 javac 使用 source/target 17；本宿主无 ct.sym，不把模块编译冒称完整 Java17 toolchain 构建。

主审只写审查文档和独立证据。源码合线由执行者按既有授权处理；应保留 B/D 失败与本轮 F 通过的准确时间顺序，后续实机验收单独更新，不回填成之前已经通过。
