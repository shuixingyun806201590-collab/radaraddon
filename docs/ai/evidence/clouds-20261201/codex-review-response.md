# 审查复核与下一步定位

针对 Claude 的 `f7c319335`，没有把建议直接当已证明的根因。游戏代码仍是 `c8371b92b` / jar `94C1EF2B`，本次先补实测，保留13区块、256远景和现有云形。未部署。

## 采纳的分析方向

应把普通慢帧与偶发长安全点分开定位，但发布成绩仍保留全部长帧。离线复算六轮最慢1%的帧，low1/low2占比分别72.1%、71.2%、76.7%、72.6%、61.9%、67.2%，与审查的总体判断一致。后续需要同时看分阶段p99、>33.3ms次数/超额时间和含全部长帧的1% low，增加统一热身与重复次数，而不是只挑单轮最好成绩。

这里有一个关键术语修正：`Route.java`的low是**低速20m/s**，不是低空；六轮low段绝对高度约329.9～330.0。不能将证据写成“20m/s贴地飞”，也不能从客户端区块到达相关性直接断言Embeddium上传已是根因。

## 第一优先建议的实测结果

用独立诊断探针只在 `CloudGlState.save/restore`、`copySceneDepth`、两个cloud事件处理器入口/出口读单调时钟。固定数组记录，飞行结束后才落盘，不做额外GL查询，不开启JFR、GPU时间查询或截图；采用原Java21调度，未采用被否决的3+3。这是定位用样本，不是正式性能A/B。

`20261201-085546-candidate-215ec`：END、航线合格，测量6114帧，云active、7071绘制帧、GL error0；35359条调用记录，无丢弃。

- 保存状态：中位0.0061ms、p99 0.0190ms、最大0.2112ms。
- 恢复状态：中位0.0031ms、p99 0.0077ms、最大0.0852ms。
- 深度复制CPU提交：中位0.0286ms、p99 0.0700ms、最大0.1963ms。
- 完整云绘制事件的CPU提交：中位0.0678ms、p99 0.1732ms、最大0.5017ms；包含保存/恢复，不可再次相加。
- 本轮最慢帧53.7548ms，其中保存状态0.0054ms，完整云绘制CPU提交0.0558ms。未复现半秒停顿。

**这轮不支持“glGet状态查询是主要卡点”。** GPU真正执行的时间不等于CPU调用返回时间，所以也不能据此说云没有GPU开销、或在所有运行中都不可能发生驱动同步。此前独立GPU测量仍须保留。

因此暂不实施“删除全部glGet并按MC默认值恢复”。OpenGL查询确有潜在同步成本（[Apple官方说明](https://developer.apple.com/library/archive/documentation/GraphicsImaging/Conceptual/OpenGL-MacProgGuide/opengl_designstrategies/opengl_designstrategies.html)），但本整合包多个模块直接调用GL，Minecraft缓存/默认值不覆盖所有3D纹理、sampler、FBO、VAO和混合状态。应先证明耗时及恢复正确性，不能为微小收益引入机体黑闪或其他渲染污染。

## 其他需要修正的建议

- 最新比较同时改变了云层和GC调度，是整体方案比较。不能把全部差值都写成云层净成本；历史同调度对照已另存。
- AFTER_LEVEL的主深度可能已为手部清除，AFTER_WEATHER捕获是之前已定位的正确性修复。不能到合成时直接改采主深度；半分辨率深度方案还须验证轮廓、近物遮挡和远景交界，不是无条件等价优化。
- Reaching safepoint含Java线程同步前的ZGC准备等待，不能一概断言某个Java循环不轮询。之前10ms超时警告已拿到线程名，仍不能证明列出者是根因。
- `async-profiler --ttsp`不是这台原生Windows游戏进程可直接运行的现成方案；[上游支持平台](https://github.com/async-profiler/async-profiler#supported-platforms)为Linux/macOS。换容器或换平台的结果不能冒充本机同环境证据。

## 下一项实验

保留相同游戏jar与Java21，在同一航线将Embeddium `updateChunks`、`uploadChunks`、`processChunkBuildResults` 和远景 `DhGroundMesh.upload` 加入CPU计时，并按完整帧起止对齐。`processChunkBuildResults`包含于`uploadChunks`，嵌套数据不重复相加。先确认普通慢帧究竟落在哪一段，再做上传预算或任务提交的代码改动。

该实验 `20261201-090011-candidate-bc5c1` 已完成：END/航线合格、6154测量帧，云active/7030绘制帧/GL0，56272条调用记录，无丢弃。保存状态p99 0.0186ms，与第一轮一致；Embeddium updateChunks p99 0.0561ms、uploadChunks p99 0.0032ms，测量段processChunkBuildResults仅2次。远景上传p99 1.1646ms/最大6.5874ms，低速段p99 0.429ms/最大2.2642ms。

本轮最慢72.7329ms帧在low2，对应远景上传0.0188ms、Embeddium更新0.027ms/上传0.0013ms、云捕获0.0427ms/绘制提交0.1015ms。**这一轮也不支持把上传预算当作主要修复点**。区块包应用、客户端tick与主线程任务尚未在上述计时内；不能将这些低耗时段相加后把剩余时间自动归为GPU。

下一轮继续保持原jar，把客户端tick、主任务队列、chunk-with-light包处理、GameRenderer以及present/帧率限制分别计时。记录是调用的墙钟耗时，含调度等待，不是CPU周期；帧关联用单调时钟与frames.csv，探针旧publishedState/publishedWorld字段未赋值，因此未使用这些零值列作阶段判断。

## 整帧拆分结果与当前边界

`20261201-090531-candidate-5a9e0` END/航线合格，测量5860帧，97141条调用记录，无丢弃。三轮都未更改游戏jar、画质、云密度/分辨率，也未升级运行环境。这些诊断不替代正式A/B验收。

- 62.4852ms帧：GameRenderer墙钟54.1675ms、客户端tick6.6117ms，重叠ZRelocateStartYoung安全点44.8422ms。因此不能把54ms全算成渲染代码工作量。
- 53.1630ms帧：GameRenderer41.1100ms，重叠ZMarkStartYoung安全点31.0627ms。
- 59.7120ms低速帧：GameRenderer35.5368ms、客户端tick15.8245ms、主任务4.6623ms、呈现0.8769ms；未重叠>3ms安全点。云提交0.2704ms、远景上传0.2852ms均包含在已有大项内。它是继续细分世界/GUI/模组渲染、客户端tick的直接样本。
- 57.4973ms和49.9355ms帧：上述主要范围尚未覆盖全部时间，且未重叠>3ms安全点。仍有未归因部分，不能补猜为GPU或区块上传。
- 整轮GameRenderer p99 17.8046ms；客户端tick p99 10.5965ms；主任务p99 3.5821ms；呈现p99 1.0771ms。区块包处理单次p99 0.7326ms，统计包含2094次调用（低速1779次）；单次成本不等于单帧总成本。

当前结论：保留Claude对短样本方差和低速段普通慢帧的提醒；不采纳“已证明状态查询/上传是主要卡点”的定性，也不推倒已获认可的云形。下一项代码级定位应围绕上面的**无长安全点59.7ms帧对应的GameRenderer与客户端tick内部**；同时用帧边界外的缺口计时区分其他等待。待定位后只改变一个因素，再统一热身、多对同调度测量，完整保留长帧成绩。未开始新运行环境尝试或上传限额改动。

原始证据在[review-followup](review-followup/)：三轮压缩CSV/GC日志、设置与航线报告、逐帧汇总、探针源码、SHA256清单。解压每个运行目录的`.gz`到同名去掉`.gz`的文件后，执行`python diagnostics/score_cpu_cost.py <运行目录>`可复算汇总。启动脚本仍依赖本机台架，不要直接拿去覆盖用户整合包。第一/二轮记录器版本分别保留为`CloudCpuCost-first-run.java.txt` / `CloudCpuCost-second-run.java.txt`；当前Java文件是第三轮版本。此轮只有诊断/文档改动，无待部署的新游戏jar。
