# FM2-0 整机台架基线（stationary / llvmpipe / 1 fps 级）

**不是用户 GPU 的数据。** 软件 GL：Mesa llvmpipe（LLVM 20，4 核 Xeon 2.1 GHz），Xvfb 1280×720，`LP_NUM_THREADS=3`。帧时间主要被软件光栅化支配，绝对 fps 无意义；只看本模组各部分 ms、A/B 差、是否周期尖峰。

## 环境
- jar：`test/fm2-0-baseline @25df9cabd`，`reobfJar --offline` + `sealCores`，**bench-key，不可部署**（容器自生成的 32 字节密钥，不在任何 git 树）。SHA-256 `b19aa666d955ecd88842892275919b41d5dbae1ca34b4ec900a48f994eb3427e`。`B-oldjar-9d9bf5376/` 为修复前 jar 的额外数据（SHA-256 `efa5cda2…a5e917`）。
- 整合包：bench/pack-jars e245836（136 个顶层 jar + 31 个 jar-in-jar，Forge 1.20.1-47.3.32），DH 2.4.5-b，用户 DH/dhground/oculus 配置。
- **偏差**：`config/canary.properties` 加了 `mixin.chunk.replace_streams=false`（否则 Canary 与 C2ME 的 DistanceManager @Redirect 冲突，进世界即崩）；用户真实 canary 配置未知。`LC_ALL=C.UTF-8`（中文 jar 名）。光影 BSL v8.4.02.2 以用户文件名 `BSL_v8.4.zip` 放入（版本与用户略不同，无用户光影设置文件）。
- JVM：JDK 17，`-Xmx6G`（5G 时堆 98% GC 抖动，作废）。每组 selfcheck 开始时机器上只有本台架这一个 java 游戏（各组 `javas-at-start.txt` 里唯一的一行是本游戏 -Xmx6G 进程，没有 -Xmx4G 的模块台架）。
- 世界：seed -6920831520268182253，快照 fb2（预热约 30 分钟后），每组从快照还原；旁观者模式静止于 -200,191,-600，yaw 180（北），pitch 10；原版视距 10、模拟距离 5；`/radar_farmesh selfcheck watch 3`。
- 0.1.6.7 版本号是源码 gradle.properties 原值。新 jar 首次启动把 dhground 服务端配置迁移为 configVersion 2（tilesPerSecond 200、threads 0），各组相同。

## 各组
| 组 | 配置 | frames | 中位/P95/P99/P99.9 ms | 1%/0.1% low fps | 本模组每帧均值 ms（render stage） | GC 次/ms |
|---|---|---|---|---|---|---|
| A | DH，mesh off | 459 | 384/439/608/930 | 1.20/1.08 | 0.16（0.16） | 5/157 |
| B | DH + mesh | 358 | 598/687/934/1326 | 0.93/0.75 | 190.1（184.1） | 7/227 |
| C | mesh only（DH rendererMode=DISABLED、enableDistantGeneration=false，跑后恢复） | 644 | 278/324/339/354 | 2.88/2.82 | 196.5（193.0） | 4/85 |
| D1 | BSL + DH，mesh off | 306 | 1013/1184/1952/1990 | 0.51/0.50 | 0.03 | 45/1913 |
| D2 | BSL + DH + mesh（meshWithShaders=after） | 294 | 1060/1221/1699/1957 | 0.55/0.51 | 163.5（143.4；parts uploaded 13.5） | 28/1318 |

**起始状态**（selfcheck txt 中 status at the start → end，wanted / come / live）：
- A、D1：0/0/0（mesh off）
- B、C、B-oldjar：1119/1119/1119 → 1119/1119/1119，**暖启动**
- D2：1119/0/0 → 1119/305/216，**冷启动**。它的 parts uploaded 13.5 ms/帧和 96 次 tier 换入是冷构建在陆续到达，不是稳态抖动；come→on screen p95 约 150 s

**B 与 D2 一暖一冷，不可比。**

所有帧都 >100 ms（软件 GL），>33/50/100 计数与“最长连续”无区分意义。完整的最慢 20 帧归因见各组 `radaraddon-selfcheck-*.txt` 的 FM2-0 段；逐帧数据在 `*-frames.csv`。

阶段中位（ms，A / B / C）：sky→solid（含 DH）322 / 467 / 156；solid→translucent 5 / 44 / 46；level end 之后 55 / 83 / 70。

## B 对 A
- 帧中位 +214 ms；本模组每帧 +190 ms，其中 render stage 184 ms（llvmpipe 上网格绘制本身就是 CPU 光栅化），tick 2.7、asks 1.5、rings 1.2、drawn tiles handed over 0.55 ms；tiles come、colours put in、parts uploaded、tiers swapped 均约 0。
- 修复前后 jar 的 B（B-oldjar 与 B）数字基本一致。

## ~1 s 周期尖峰
在本机**无法判断**：帧周期本身 0.3–1 s。局部尖峰（>2 倍局部中位）每组 0–4 个；A 有 4 个，间隔中位 0.93 s，样本太少。50 ms 网格上的自相关峰值都落在最小滞后 0.2 s（序列平滑），没有出现 1 s 峰。要回答这个问题需要真实 GPU。

## selfcheck 在 mesh off 时的其他表现
- 修复后 A/D1 能结束并写出文件。tick 部分为 0（设计如此，只计 mesh tick）。
- 头部 `Distant Horizons:` 一行在 A、D1（mesh off）报 `no DH (0 passes)`，D2（BSL + mesh）也报 `no DH (0 passes)`，但 DH 实际在画（见截图）。这一行看来只统计网格的 DH pass，在 mesh off 或光影开启时不能代表 DH 状态。C 报 `DH there, no depth texture now (285 passes)`，B 报 `walls … covered (second pass) (189 passes)`。
- D2 的 `parts uploaded` 每帧平均 13.5 ms（B 为 0），只记录现象。

## 开放观察（墙/覆盖线，不下结论）
- 预热中 DH 朝北、东、西都画 LOD（`prewarm-dirs-N-E-W.png`，朝东那张里有一块悬空的灰色 DH 截面），朝南（出生朝向，原点方向）30 分钟内什么都没有。F3：World Gen Done 661→5277，LOD Builder 4213、Update Propagator 109 一直不变（`prewarm-south-f3.png`）。后来几组朝南已出现少量冰山 LOD。
- 原版加载区内有黑色方洞，在 mesh=false 的预热中也出现，不是本模组造成的。
- B 的结束画面中，加载区边界处有细白线（`B-end-view-north.png`）。
- 加载区边缘的原版石质截面墙（A 类）出现在初始朝南画面中。

## 追加组（同一 jar 25df9cabd，fb2，stationary 起点）
| 组 | 起始 → 结束（wanted/come/live） | frames | 中位/P99 ms | 本模组每帧均值（render stage）ms | 其余 |
|---|---|---|---|---|---|
| A-turn（DH，mesh off，xdrive 匀速转 yaw 约 6°/s） | 0/0/0 | 430 | 400/1655 | 0.16（0.16） | GC 16 次 877 ms；局部尖峰 16 个，间隔中位 1.69 s（转向时 DH 在加载新方向） |
| B-turn（DH + mesh，同样转向） | 1119/1119/1119 → 同（暖） | 360 | 520/698 | 163.1（158.0） | tick 2.3、rings 1.2、asks 1.2；asks/uploads 并没有因为转向而上升（网格瓦片与视角方向无关） |
| B-cold（DH + mesh，进世界 20 s 就开始） | 1119/431/278 → 1119/1119/1119（冷） | 370 | 507/717 | 167.2（161.8） | parts uploaded 0.22，最多 36.0；colours put in 0.07；tier 换入 0.02 |

- B-cold 和 D2 才构成冷启动的一对；D2-warm 已作废（容器重启），会重跑。
- 作废记录：B-cold 第一次因 SETTLE=0，按键在聊天框打开前就进了游戏，`selfcheck` 里的 k 触发 Oculus 切换光影；现在脚本在 selfcheck 没启动时直接判作废并退出。
| D2-warm（BSL + DH + mesh after，等到 come=wanted 才开始；预热约 35 分钟） | 1119/1119/971 → 1119/1119/1119（暖） | 69 | 1926/1998 | 291.5（276.1） | **GC 受限，质量差**：selfcheck 墙钟 12.6 min，期间 306 次回收共 11.2 s，堆最多 5334/6144 MB；parts uploaded 6.5，最多 39.7；asks 最多 50.3；tick 最多 51.2 |

- D2-warm 与 D2（冷）都受软件 GL 和堆的限制。D2-warm 在长时间预热后堆接近满，帧时间被 GC 主导，不能用来比较本模组各部分的稳态开销，只能说明暖启动时 uploads 不为 0（6.5 ms/帧）。
