# GPT 第二轮验收：AGM 气动与区块优化

- 日期：2026-10-13；状态：**changes requested，本轮不通过**。实现owner：Grok；验收：GPT。
- 审查代码提交 `7dcc2be`，交付卡提交/复测HEAD `3e72ee4`。复测开始工作区干净，测试期间源码未改；本轮仅写验收文档及诊断脚本，不修改游戏实现。
- 本机仓库 `C:/Users/ZhuanZ（无密码）/Projects/radaraddon`；总体范围仍为[AGM总卡](2026-10-13-agm-complete-grok.md)。[第一轮原卡](../evidence/2026-10-13-aero-review/round2/round1-task.txt)保留历史缺陷与证据，不能把旧失败当本轮结果。

## 已确认的进展

- R1：SurfacePassGate目标速度由格/秒除20后参与相对速度运算，修复单位混用。
- R2：整形豁免仅在MID处理，已承诺末段不会因再次远离56格而重获豁免；原反例通过。
- R3：缓存起始弹轴，同tick重复同舵令的结果现在一致。仍积分2次，但不再多转一次；这只证明该反例幂等，不代表所有hold/pending/模式切换已验。
- R4：Gate已改用MunitionKinematics世界位置与世界速度；源码路径修复，真实旋转船坞未验。
- A05/A06：两份AGM trail的前10tick乘速已删除，GPS的9.0上限入参已改0。A07新AgmFamily把1/3和2/4分别接入贴海/攻顶profile。
- 本轮实跑原两个探针均exit 0，workspace check通过。**R5仍未关闭**，原因如下。

## S1 / P1：新增流体API不存在，阻断完整构建

位置：`src/main/java/com/yourname/radaraddon/vs2/WorldShipRayClip.java:345`，`sectionMayHaveFluid`调用 `sec.getFluids().maybeHas(...)`。

项目使用Minecraft 1.20.1，LevelChunkSection具有getStates、getFluidState和maybeHas(BlockState谓词)，没有getFluids。已核对Mojang官方1.20.1服务端映射及原版jar；这不是被try/catch容错的运行异常，Java必须先能解析方法。完整Gradle启动失败与本缺陷独立，不能说已经收到完整工程javac报错。

修改：使用1.20.1实际API，从BlockState调色板检查 `state.getFluidState().isEmpty()`，例如通过getStates().maybeHas；保留含水方块/静止水/流动液体。不得以isRandomlyTickingFluids代替“是否有液体”。真实依赖编译通过后，用生产WorldShipRayClip测试干段、水段、水logged及区块边界。现有terrain测试用替身替换了该类，无法发现本编译错误。

证据：[官方映射](https://piston-data.mojang.com/v1/objects/0b4dba049482496c507b2387a73a913230ebbd76/server.txt)、[API核对摘要](../evidence/2026-10-13-aero-review/round2/api-and-probe-check.txt)。

## S2 / P2：服务端区块高度替换漏掉+1

位置：`src/main/java/com/yourname/radaraddon/RadarSeaMask.java:152`，seaFromChunk直接把chunk.getHeight当原level.getHeight使用。

Mojang原版1.20.1字节码确认：Level.getHeight读取chunk高度后+1，ChunkAccess.getHeight返回最高占用方块Y。这里换API后未保持语义；后续surface-1会多向下检查一格，返回的低地高度也少一格。一层浅水若下一格是固体，可能漏检水面而回退声明海平面，影响AGM贴海/海陆判断。

修改：在已加载区块路径恢复原world-height语义，保持客户端/服务端一致；回归干燥低地、高地浅水、深水、自定义海平面以及未加载列。不能为修高度重新引入加载区块的API。[实际字节码](../evidence/2026-10-13-aero-review/round2/height-bytecode.txt)。

## S3 / P1：规避场景在第一次命中后仍继续，删断言不能算验收

位置：`tools/ai/probe_flight_kernel.py:140`，规避开始前直接continue，连dist<4都不检测；第161–163行把AAM数量断言改成打印计数和两个静态gate例子。

本轮给同一探针只添加观测，保持轨迹和生产公式不变：**12/12 AGM、12/12 AAM在规避开始前就进入探针自己的4格命中范围**。AGM case1在tick10距离0.6487，而规避在tick14才开始；AAM更早。之后仍继续飞并统计二次接近，因而“AGM 0/12”不能证明首次躲开后的表现。当前AAM second=8也不能当游戏概率；把输出命名为forwardHemisphere没有验证首次未命中、再次接近角度和样本有效性。

新增审查断言 `no contacts before evasion` 实跑exit 1；[复现脚本](../evidence/2026-10-13-aero-review/round2/trace_pre_evade.py)、[失败日志](../evidence/2026-10-13-aero-review/round2/pre-evade-assertion.txt)。脚本只是对原Java harness加计数/断言，直接编译当前生产公式。

修改：全时段检查首次接触并终止命中弹体；把规避安排在首次接触前，保证目标连续运动。独立记录首次最近点、首次未命中、分离、再次接近及接触，首次脱靶有效性不能用整段minAfter代替。按真实LOS角和能量区分再拦截，不按输出标签分类。恢复对AGM/AAM/SAM行为的有效断言及正常命中正例；若调整建议2/12门槛，先给轨迹/基线证据说明，不能删除门槛后宣布通过。还须证明原基线能暴露bug。

## 未交付或未验证的部分

- A10仅查询期单列缓存、流体段筛选和海面getChunkNow，且有S1/S2；没有缓存失效/真实形状/无加载的完整测试和性能采样，不能称性能目标达成。
- A11明确未做，旧AGM仍走实体tick；沿途加载问题的迁移部分未交付。
- A08/A09/A12的合同/模式/存档、安全期/入水/引信、客户端/专服/多人仍未运行；不把“未改”当“已验证”。

## 给Grok的返修提示词

读取AGENTS和本卡，先修S1真实API、S2高度语义，再修S3轨迹/接触统计。别改生产命中/伤害来迎合测试；别仅扩大容差、删除门槛或换标签。对改动的区块生产类加真实依赖编译和严格世界边界用例；两份气动探针应覆盖真实输入契约。逐项回填总卡A01–A12，明确A11和实机部分仍未完成。附新提交、日志、构建seal与客户端/专服证据后标review，交GPT复核，不自行标通过。

## 执行结果与限制

- [气动探针](../evidence/2026-10-13-aero-review/round2/probe.txt)：exit 0；[生产入口替身](../evidence/2026-10-13-aero-review/round2/acceptance.txt)：exit 0；审查新增前置命中断言exit 1。
- [compileJava --offline](../evidence/2026-10-13-aero-review/round2/compileJava.txt)：exit 1，Gradle仍在启动时遇到Unable to establish loopback connection。未得到全量源码编译结果，未打包、未封存、未部署。
- kernel/G2/G3/G4生产公式本轮未改，沿用第一轮通过记录，未冒称本轮重跑。两个探针也不覆盖新增WorldShipRayClip生产API。
- 本轮证据下载来自Mojang官方元数据并核验SHA1，详见[环境/复现说明](../evidence/2026-10-13-aero-review/round2/README.md)。无实机性能/命中率结论。
