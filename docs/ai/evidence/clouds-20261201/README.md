# 体积云交给 Claude 的审查入口

用户 2026-12-01 要求先推 GitHub，请 Claude 检查方向。当前停止追加实验，**未放行发布、未替换海猴**。原包仍 54877AF3。用户认可 R7 云形方向；性能没有稳定保住，不能把视觉认可等同性能通过。

## 从哪里读代码

源码比较基线 `1197963bb` → 游戏代码头 `c8371b92b6ef`。封存候选 SHA-256：`94c1ef2b988c89e232f28a5eea0ad4247c4c70f2dee0d2dce30a5a1fabdb3cdd`，`reobfJar --offline` / sealCores 已通过。此后交接提交只增加证据、文档。

- `src/main/java/com/yourname/radaraddon/dhground/client/cloud/CumulusRenderer.java`：事件阶段、矩阵/深度捕获、半分辨率历史缓冲、绘制提交。
- 同目录 `CloudGlState.java`、`CloudProgram.java`：GL 状态隔离与纹理/着色器管理。
- `src/main/resources/assets/radaraddon/shaders/cloud/cumulus.frag`：密度、光照、自适应步进、时间重投影；`composite.frag`：深度感知上采样与地形遮挡。
- `dhground/client/FarFxDepth.java`、`DhGroundMesh.java`：远景深度共享；`FarAtmosphereScreen.java` / `FarAtmosphereMenu.java`、`DhGroundConfig.java`：独立开关。
- [完整任务卡](../../tasks/2026-12-01-volumetric-clouds.md)保留失败尝试与证据，避免重复走过的路。

## 请优先审查

1. **先拆开两类问题**：云绘制的稳定新增成本，与旧云/新云都可能发生的长安全点等待。不要把关云也出现的 494ms 全归因于云，不要据此忽略新云 low 帧回退。
2. 检查渲染流程是否存在 GPU/CPU 同步、冗余深度拷贝、读回、资源分配或事件阶段错误。最新缩减深度捕获状态事务后还缺完整状态比对实机验收。`harness/pending-state-test` 仅已写源码，**未执行**。
3. 检查重投影与高速运动/相机切换：历史深度、遮挡、密度移动、视口和帧间时间是否一致；避免靠强模糊掩盖伪影。方向保留自然积云/大云墙/低雾，不能退回球团或网纹墙。
4. 检查测试方法：每轮测量段约 60 秒，虽有三对但方差明显；是否须热身、延长及固定编译/分配状态，避免启动阶段扰动导致误判。不得丢弃长帧后宣称提升。
5. 提出能区分假设的下一项实验，优先代码层面且不降画质。不要继续无依据轮换 JVM 参数。

请输出有文件/位置与证据的缺陷、尚需测量的问题、建议修复顺序；不要直接认定 30 帧 low 已达成。保留 13 区块 + 256 远景、用户存档、其他会话武器工作。

## 三组最新原始对照

`comparison-release-flight-94c1ef2b988c.{json,csv,png}`。这一组明确是**原有云层+原 Java21 调度**对**体积云+3 young/3 old GC 线程固定调度**，不是云算法单变量测试。同一候选 jar、冻结探针、起点、全新地形、1600×900、10547MiB、视距/模拟距离/光影/帧率设置；实速20↔210m/s、真实 VS 载机与乘员第三人称，照片和 JFR 关闭，spark 自动采样关闭。原有云层并不是无云画面。

- 第1对 low 24.5771→29.4218；最大帧493.9642→67.7793ms。
- 第2对 low 32.6617→27.0673；最大帧69.5041→203.5478ms。
- 第3对 low 33.2424→28.9012；最大帧72.1777→79.4198ms。
- TPS 六轮均约20。第2/3对 low 回退，候选第2轮超过100ms，**该整体方案不通过，不部署3+3参数**。

`runs/`含六轮原始 frames/ticks CSV、END、航线资格、设置及轻量 GC/安全点日志。`1% low = 1000 / 最慢 ceil(N×1%) 帧的平均耗时`；仅排除预设 approach/ended 阶段，不删除长帧。可在任何有 Python 的机器运行 `python docs/ai/evidence/clouds-20261201/verify.py` 独立复算。哈希核对成功仅证明证据一致，不代表性能通过。

另保留 `comparison-flight-3e83fce3a662` 与 `comparison-flight-ddef7fa45a27` 的三对历史结果，它们是同 Java 调度的云单变量对照；完整原始运行仍在本机 `D:/CodexBuilds/radar-bench-1129/cloud-1201/runs/`，本次未上传全部旧运行。早期单轮/GPU计时/完整JFR均属诊断，不混入正式成绩。

## 已知长帧证据和边界

旧云 `081216-base-3b0a9` 最大494ms，与 Reaching Safepoint 509/445ms邻近；新云 `081952-candidate-93909` 最大203.548ms，邻近 ZMarkEndYoung 等待386.577ms。实际 At Safepoint 很短，不能简单说是“GC清理花了半秒”。Java21进入安全点前也同步ZGC内部工作，超时警告列出的线程不必然是根因。

独立GPU诊断曾测云绘制中位1.090/P95 1.685/最大2.156ms，深度捕获最大0.331ms；**那轮未复现半秒长帧**，不能排除其他帧GPU同步。微优化原生viewport缓冲绕过的是 GetIntArrayElements，**不是** GetPrimitiveArrayCritical，不能冒称修复长GC停顿。

Java25仅在隔离台架试启动，`084026-candidate-e4979` 退出1，未进入世界：ASM/Mixin拒绝 class major69，随后 Minecraft 类元数据解析失败。见 `java25-startup-failure.txt`。没有改生产Java、PCL、模组依赖，也没有Java25性能结果；不继续强行升级整个依赖链。

## 真实画面与未验项

![用户认可方向的实际云墙](actual-cloud-wall-r7.png)
![实际低空雾带](actual-low-fog.png)

上述为早于最新GL事务优化的实机R7与低雾轮，非最新94C1视觉验收。云墙、地形/机体遮挡及菜单四种组合曾通过；截图轮不用于性能。94C1无截图性能轮云 active/GL error0，但这不能代替逐项状态泄漏/窗口尺寸变化/高速重投影视觉检查。未验证完整shaderpack兼容。只承诺客户端视觉天气，不包含雷暴伤害或真实气象物理。

探针 SHA-256 `4004367192d6ea98c174dcccacf4935f8cc8ccaa940ddbc7589baa4602328b09`，附原探针jar与相关源码。`harness/`是实际台架工具快照，仍含本机路径；复算使用上面的独立verify入口，启动新实机须按任务卡准备台架，禁止直接覆盖正式整合包。
