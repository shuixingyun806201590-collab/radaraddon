# 普通游玩 R4：颜色临时数组复用与分配取证

- 状态：已通过 PR #25 合入 `integrate-20261014`，实际合并树及生产读回核验通过；未部署，未宣称低帧或 177ms 长帧已经解决。
- 用户目标：普通游玩卡顿继续优化；先前“你做的直接合线就行”授权继续有效。本次输入为最新实机复测截图，已读取其原始报告和压缩日志。
- 固定生产基线：`integrate-20261014@e52c57610489900b770c9147ffafee49d3c2769d`。
- 实机证据固定于 `verify/render-integrated-20261203@24d316be202c06217e532e66437f297ad5e6adc8`，该验证分支是 e52 的文档/测试子提交，不擅自把它的工作树当生产分支。
- 执行：root 总成/证据/提交；r4_alloc_audit 仅颜色生产类与新顶层 scratch；r4_colour_tests 独立 Java 行为/分配探针；r4_trace 原始日志核验与离线 JFR 取证工具。
- 审查：root 审生产与测试；生产作者独立审测试，测试作者独立审生产；诊断工具由非作者复核。正式审查固定真实远端提交后执行。
- 构建负责人：root 核验本环境独立编译；完整 Windows Forge 构建与实例验收因环境不可访问，明确 NOT_RUN，不把 e52 实测构建移作本轮成绩。
- 源码/工具提交：`perf/render-memory-pressure-r4-20261203@f5d2df67b35a0a5b705df02aaa854e97b2b42f4b`；后续审查/交付记录仅改文档，生产/工具冻结 hash 见证据。
- 合并提交：`a78898c9593134e2ccb8ebc932797212e6cfef69`（PR #25）；后续交付记录仅修改本卡、合并收据与自己的交接条目。
- 环境：Linux JDK21 可运行独立 Java，完整 Windows Forge/正式游戏实例不可访问；合线不等于构建部署或实机收益。

## 1 本阶段必交项

1. 减少已证实的 `DhGroundMeshColours.pixels()` 每次四个临时数组分配；输出数组保持独立所有权，像素计算及画质不变。
2. 用实际生产 Java 方法的逐像素对照、并发/跨任务/异常恢复与真实线程分配计数验证，旧代码不能满足新的分配预算。
3. 补上原记录器缺失的对象/线程分配取证入口，实际 JDK21 验证配置与输出；原始数据不改写，缺证据不填零当结论。
4. 固定源、结果、独立审查与范围后，按现有授权推送合线；未能执行的整包/实机项目明确保留。

## 2 范围与不变量

已查技术索引并读取 TK-023：贴图片各自所有、离开归还；水面与判水同源，地面是真海床；取色高度必须与网格面一致；不得丢尚未替代的覆盖、改 LOD 过渡或让位规则。当前只复用纯临时数组，不改上述算法。

- 生产范围为 `DhGroundMeshColours.java` 和新顶层 `DhGroundColourScratch.java`；不改 HUD、云 shader、DH/VS 库、堆大小/GC 参数或正式配置。
- 每调用线程固定四个 32×32 临时数组：三个 double[]、一个 boolean[]，payload 25,600B。当前颜色线程池为 1–3 线程；这是每线程保留量，不能宣称任意未来调用场景全局永远只有三份。
- `out int[2048]` 仍逐任务新建，跨 COLOURED/RECOLOURED 队列交渲染消费，绝不放入复用区。scratch 不保留 world、tile、biome 或其他任务对象引用。
- depth/bedDepth/isWater 每次使用前全量覆盖，near 仅消费本次已填前缀。保留原四参 `depthKnown` 的任意 side 行为；pixels 用私有重载传入 scratch.near。
- 不以 DH/VS 的受阻小对象分配位置推定堆压力来源；不将并发 Major Collection 时长或到达安全点时长直接算成整段 STW。
- 不重新尝试已撤回的 R3 云候选，不用采样计数下降推导实机 FPS。

## 3 输入依据

[原始实测卡](https://github.com/shuixingyun806201590-collab/radaraddon/blob/24d316be202c06217e532e66437f297ad5e6adc8/docs/ai/tasks/2026-12-03-render-integrated-retest.md)：旧版/新版原配置/新版兼容分别为平均 74.34/69.14/73.61 FPS、1% low 19.60/16.14/20.01。每条件一轮；尚未证明整体收益。正式包未替换。

- 原配置 row11047：85.9591ms 帧内 `jdk.ZAllocationStall` 55.5734ms，DH Mat4f.copy 为受阻位置。
- 原配置 row11074：62.4433ms 帧内同事件 52.381ms，VS getIntersecting 为受阻位置。
- 同时多个线程分配等待；GC221/222 是年轻代 collection，总堆使用 10342M(98%)→10292M(98%) / 10134M(96%)。随后 GC223 到 9100M(86%)。这些数值不是堆转储中的保留者排名，也不是已经测得的完整 live-set。
- 第二帧附近 ZMarkEndYoung 的到达安全点 153.2016ms，而 At safepoint 0.0281ms；区间早于该帧开始，不能整段相加。36.179s Major Collection 是并发周期。
- 兼容 row6314 的 177.1232ms 长帧中 terrain 110.2837ms，但无对应 Render 栈；row6706 的 122.2153ms 主要是 post 111.019ms，同样缺栈。原因继续未知。
- 原冻结记录器没有显式启用 ObjectAllocationSample / ThreadAllocationStatistics，原始 JFR 只在 Windows 本地。当前没有每模组分配率或最大保留者证据。
- 本模组颜色函数五数组 payload 共 33,792B，其中四个临时数组 25,600B。此为源码可确定的独立减分配机会，**尚未证明它主导上述实机卡顿**。

## 4 固定验收

- [x] 实际生产类/方法及依赖编译，清楚记录哪些是边界 stub，不能冒称整包通过。
- [x] 新旧完整 2048 像素逐整数一致：海陆/混合/未知水深/边界/颜色模式等输入，原阈值不放宽。
- [x] 连续不同 tile、保留旧输出、至少三线程、异常后恢复；没有跨任务污染或输出别名。
- [x] 原四参 depthKnown 任意 side 保持；生产 scratch 仅纯原始数组且有界，无世界对象保留。
- [x] 实际 ThreadMXBean 预热后分配字节下降；旧代码准确不能满足新预算；记录完整方法成本与局限，不推导 FPS。
- [x] JFR 配置按 JDK21 真实元数据校验，实际小型录制/读取验证；估算权重、线程计数、并发 GC 与暂停分别说明。
- [x] 独立远端审查、原始日志/哈希、GitHub 读回、基线/差异范围/合并树核对。
- [ ] 完整 Forge reobf/seal、正式实例部署、同航线无额外诊断的多轮平均帧/low/p99/>50ms 与视觉验证。

## 5 源码、测试和结果

固定源码/工具提交 `f5d2df67b35a0a5b705df02aaa854e97b2b42f4b`，生产差异只有下列两类。已将 52 份交付文件从 GitHub 逐份读回与本地原字节/Git blob 核对，全部一致；merge-base 为 e52，ahead 1 / behind 0。详见 [远端收据](../evidence/render-memory-r4-20261203/remote-publication.json)。

### 5.1 生产修改

只修改 `src/main/java/com/yourname/radaraddon/dhground/client/DhGroundMeshColours.java`，新增同目录顶层 `DhGroundColourScratch.java`。四个临时数组每线程复用；输出仍逐任务分配。源码审计、基线 Git blob、完整 diff 与冻结 hash 见 [证据目录](../evidence/render-memory-r4-20261203/)。root 已独立审查覆盖写入、near 前缀、队列输出所有权和 TK-023 不变量。

### 5.2 实际 Java 回归

[探针及命令](../../../tools/ai/farmesh_colour_regression/README.md) 编译完整 9 份 e52 原生产类及新增 scratch；没有提取/改写像素算法。Minecraft/Forge 注册表、群系属性、配置和 GPU API 使用列明的边界替身，GPU 入口执行即失败。

- 352 组 serial 输入，288 次三线程同步调用，640 份延后保留结果，12 次异常后恢复，82 组原四参数 depthKnown 检查，全部通过。每版本累计比较 2,056,192 个像素整数。
- 新旧输出/原始 double 位/计数共 3,468,936 字节逐字节一致，SHA256 `f1b3a246ff59d3d71c51148aaf970f3cc961a1d45e3ed2203bf111dd78d9904b`。
- 实际 `ThreadMXBean`、每 profile 256 次预热、每批 256 次、每版本两个独立 JVM 共六批；输出逃逸，计量外生成输入和打印。新预算预先为 32,768 B/次；所有旧批次超预算，所有新批次满足预算。

| pixels 输入 | 旧 B/次 | 新 B/次 | 实际减少 B/次 | 旧/新 CPU 中位 ms/次 |
| --- | ---: | ---: | ---: | ---: |
| 陆地 | 51,168 | 25,504 | 25,664 | 0.732 / 0.754 |
| 已知水深 | 51,248 | 25,584 | 25,664 | 0.577 / 0.532 |
| 未知水深 | 51,200 | 25,536 | 25,664 | 4.297 / 4.334 |
| 粗层艺术色 | 51,424 | 25,760 | 25,664 | 3.503 / 3.552 |

实际减少量包含四个数组头，比源码 payload 25,600 B 多 64 B；这些独立 fixture 中完整方法分配下降 49.91%–50.16%。CPU 样本范围重叠、有快有慢，**没有宣称 CPU/FPS 提升**。颜色任务真实调用率和整套 JVM 分配份额未测。

[结果 JSON](../evidence/render-memory-r4-20261203/colour-results.json) SHA256 `f599d34a98bc36ea480f6daf8ae1e8e0ad3af1a53059bc86a6745ac33b9f528c`；[原始日志](../evidence/render-memory-r4-20261203/colour-results.log) 保留命令、编译警告和全部批次。当前精简 JDK21 缺 ct.sym，`--release 17` 不可用；使用显式 `-source 17 -target 17` 并检查 class major 61。**Java17 API 面、完整 Forge/reobf/seal、GPU、游戏帧率均未验**。

### 5.3 分配取证工具

[工具说明与主会话命令](../../../tools/ai/memory_pressure/README.md)：显式 opt-in JDK21 JFC，分配样本带栈、限流目标 100/s；线程近似累计分配每秒一次；heap/GC、安全点/VM 操作保留原始 UTC 时段及关联 ID。离线 reader 按线程/类型/栈输出样本权重和线程计数差值；不把缺失事件填成零分配，不将 GC 周期/安全点同步相加当 STW。不导出完整启动参数或系统属性。原记录器和正常 FPS 验收轮不改动。

- 作者在实际 OpenJDK21.0.13.1 中录制约 5 秒独立 fixture：405 个带栈分配样本、72 条线程统计、10 次 GC、20 条 heap 边界，metadata/有效 setting 核验通过。官方 JDK `jfr print --json` 交叉检查分组、差值、ID、窗口和缺事件控制；原始压缩 JFR 与导出随工具保留。
- root 作为非作者运行固定工具的新 fixture：412 个样本、72 条线程统计、15 次 GC、30 条 heap 边界，独立验证通过；同时重读作者原始 JFR，10 份导出逐字节重现，并从官方 JSON 重新计算分组/计数/ID/窗口。详见 [非作者收据](../evidence/render-memory-r4-20261203/root-memory-review.json)。
- 两轮均为独立 G1 JVM，只在 fixture 内调用一次 System.gc() 人工验证事件路径；没有游戏运行、堆/collector 参数改动。没有观察到 ZAllocationStall/GCPhaseConcurrent/DataLoss，不能据此声称 Generational ZGC stall 路径实测通过。目标 Microsoft21.0.7、Windows attach、容量溢出和 >48 帧截断路径仍未验。
- 使用时保留原 whole-frame CSV 并按同一 UTC/epoch 区间关联；额外采样轮与无此额外诊断的 FPS 验收轮分开。177ms 帧仍需对应 Render 证据，不能保证此配置就能定位它。

完整 Windows 构建/重混淆/封存、正式包替换和游戏内视觉/帧率验收均 **NOT_RUN**。原实机报告属于 e52，不能移作 R4 成绩。

## 6 失败尝试和边界

现有原始数据不足以定位最大分配者或保留者。减少颜色临时数组与进一步取证分开验收；即便局部少分配，也不声称 52/55/177ms 长帧已消除。没有精确 pixels/s 计数，历史“200 tiles/s”及 COLOURED_IN 到达 EMA 不用来计算本轮实测 MB/s。

全仓 `python tools/ai/workspace.py check` 在本次部分源码工作区退出 1：许多旧链接/守卫脚本和 DH jar 未下载，基线交接本已有 11,542 B、超过 10 KiB 预算。没有将它记为 PASS，也不改写其他 owner 的交接来清理历史项。本次自己的条目已缩短；新任务/经验/工具文档相对链接另行核对。完整日志随证据保留。

## 7 交付与部署

完成固定可用检查后直接合线，无需重新请求用户授权。只修改自己交接条目；合入源码、构建产物、实际实例应用分别记录。完整 Windows 运行环境不可访问时明确 NOT_RUN。

PR：[#25](https://github.com/shuixingyun806201590-collab/radaraddon/pull/25) 已合入 `integrate-20261014`，[合并提交](https://github.com/shuixingyun806201590-collab/radaraddon/commit/a78898c9593134e2ccb8ebc932797212e6cfef69)。本会话未替换正式包或游戏配置，未创建可部署的 Forge jar。源码变化不涉及网络字段、存档键或蓝图数据。

主会话接续：

1. 从最终 `integrate-20261014` 构建，按 AGENTS_DEV_ENV 执行完整 `reobfJar --offline` 并确认 `sealCores`、jar 内源码标识及 SHA256；先保留既有产物，关闭对应测试进程后再换包。
2. 比较 e52 与本轮源码时，双方用相同 IF 设置、其余模组、种子/新世界规则、航线、分辨率/视距和预热，至少三组对照并交错运行顺序。兼容设置本身不得混进代码差异。记录平均帧/FPS、1% low、p99、>50ms 数和最长帧，同时核对海岸/海床/冰水和 LOD 视觉。
3. 正常 FPS 验收轮不启用本轮额外分配配置。另开短诊断轮，先在实际 Microsoft21.0.7 上验 metadata，再采集同航线的分配/线程/GC/安全点数据；保留原 frame CSV、GC/safepoint 日志和记录范围。按时间关联，继续查主要分配来源及 177ms 帧的 Render 证据，不通过改堆大小/画质替代本轮代码验收。

## 8 独立审查

root 已作为非生产作者审查真实 diff 与所有权；r4_alloc_audit 已作为非测试作者核对冻结探针、48 条实际测量记录与原始输出，结论见 probe-review.json。root 已非作者实跑固定 JFR fixture/reader，并复现作者原始导出。原始实机证据已经由 r4_trace 核验 Git blob，root 对照读取了任务卡、GC/safepoint 原文和冻结记录器事件配置。

正式远端审查由非生产作者 r4_colour_tests 执行：[审查报告](../evidence/render-memory-r4-20261203/colour-production-formal-review.json)。固定审查 HEAD `1c87e5fc4f0c6d9a1cdbffdd9a4a9622451a2fe7`，独立取回 36 份远端文件并逐一验证 Git blob，在全新副本重新编译/运行完整探针，exit 0；[原始日志](../evidence/render-memory-r4-20261203/colour-remote-results.log)、[结果](../evidence/render-memory-r4-20261203/colour-remote-results.json)、[远端收据](../evidence/render-memory-r4-20261203/colour-remote-receipt.json) 随提交保留。

远端复验再次得到同一完整输出 hash 和每调用 25,664 B 的分配下降；CPU 时间仍不作提升结论。第 4 段 1–7 项通过，第 8 项 **NOT_RUN**。审查结论为 `APPROVE_AUTHORIZED_SOURCE_MERGE_WITH_EXPLICIT_NOT_RUN_LIMITS`，没有源级阻断。

首次 GitHub 合并预览 `230a7d8f501e845c9a82e35e78df7752f6244bc2` 的 tree 为 `9e3fc308eade30a18f68e4032e6632eae3124434`，与固定审查 HEAD 完全一致；审查者独立 compare 也为零文件差异。因此本次远端实际测试覆盖该精确合并树中的相关生产/探针范围。使用服务端合并预览作树核验，**没有声称在部分工作区运行了完整本地 git merge-tree**。GitHub status contexts/check-runs 均为 0，不能称 CI 通过。

审查后的 `e46fc03b05f1607cc8aec010af119d073f4625a7` 只有 7 份文档/证据变化，生产/工具不改，逐文件远端读回一致。最终合并预览 `8dfe1aa33e6d146eeeaefcce73f26aba52d8b702` 与 PR head 的 tree 均为 `b54c71df360845fe350fc1e3a003958c12ac2207`，父级是 e52 与最终 PR head；合并前 integration ref 仍为 e52。合并 API 使用 expected_head_sha 锁定该 PR head。

实际合并提交 `a78898c9593134e2ccb8ebc932797212e6cfef69` 的 tree 与最终预览完全相同、父级正确；GitHub PR 状态 merged=true，整合线 ref 已读回该提交，两份生产源码也再次逐字读回一致。[交付收据](../evidence/render-memory-r4-20261203/merge-receipt.json) 记录实际 hash 与未验项。至此源码交付/审查/合线完成；第 8 项仍 NOT_RUN，实机收益不外推。
