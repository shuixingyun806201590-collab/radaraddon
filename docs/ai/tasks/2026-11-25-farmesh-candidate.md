# FAR-MESH 候选版交付卡（11-25）

> 出包：`release/0.1.6.9-20261125`（基于 d28c87917 + AIRC 8ab82518a/f9a9cdb30 默认值）。meshComposite/meshWaterOptics/meshArtAo/meshClouds 默认开 = 用户 11-25 当面指示；后三项未过台架门槛，已如实告知并写入发布说明。自适应加密另备 `feat/farmesh-0169-adaptive`（协议 8），待台架B 与用户决定。

- 状态：候选中（未出包）；负责人：统一深度合成会话（AIRC 指派）；审查：AIRC
- 分支：`feat/farmesh-unified-composite`（候选基线；提交号以本卡末「候选提交」为准）
- 合入：水色/卡顿 `2bc02d69c`、服务端 `9859a528f`、`test/fm2-0-baseline`（FrameTrace、自检）、原实现会话天空修正（`faaab531b` 已在基线）
- 门槛：`2026-11-24-farmesh-release-gate`（不删改）；合成路径细节见 `2026-11-25-farmesh-unified-composite`
- 部署：本卡不部署；出包由集成会话按 AGENTS_DEV_ENV

## 1 范围（AIRC 11-25 冻结）
收：卡顿修复（rings 剪枝、取色出线程、分帧上传）；服务端队列改写、final 高度默认开、格角采样 v7、configVersion 升级；两遍深度合成；群系水色 + WATER-1 海床着色；夜/雨/正午白带修正与黄昏方位加权（V8 不退步）；光影开而网格未画的提示；自检命令与逐帧取证。
不收（默认关或不合入）：t0 自适应加密、meshCells 改动、L0 真实高度与落盘（meshTruthHeights=false）、DH 数据 L1 接入（dhprobe 只留命令）、水面光学 / AO / 远云 / meshArtLight、光影路径改 prime；meshWithShaders=off。

## 2 默认值表（config/radaraddon-dhground.toml）
| 键 | 默认 | 说明 |
|---|---|---|
| client.mesh | false | 总开关；用户自己的配置已是 true；服务器其他玩家默认由用户定 |
| client.meshComposite | **true**（用户 11-25 指示，AIRC 8ab82518a） | 两遍深度合成；false 为旧路径（AFTER_SKY 单遍 + meshDhCover） |
| client.meshWithShaders | off | 光影下网格不画（DH 盒子替），聊天/status 有提示 |
| client.meshDhCover | true | 旧路径的 DH 覆盖遍（回退时用） |
| client.meshArt / meshArtSky / meshArtCloudShadows | true | V8 霾带、天空着色、云影 |
| client.meshArtAo | **true**（用户 11-25 指示「默认开启」，AIRC f9a9cdb30；未过门槛，发布说明已写明） |
| client.meshWaterOptics | **true**（同上；未过门槛，已写进发布说明；关时为冻结版水面算式） |
| client.meshArtLight | false | |
| client.meshClouds | **true**（同上；configVersion 4 把旧 false 改 true；未过门槛，已写进发布说明） |
| client.meshCurvature / meshPlanetKm | true / 300 | 合成帧上曲率在原版/DH 范围外才开始 |
| client.meshCells / meshKm | 48 / 64 | 不改 |
| client.meshCornerCurve | false | |
| client.meshPutQuota / meshBatchUpload | true / true | 到片率配额放入、合批上传。注意：慢帧 2% 下限不受 meshPutQuota 控制，故 meshPutQuota=false 的对照组**不是**候选前行为 |
| client.horizonDisk / meshSky | true | |
| server.meshFinalDensity / meshFinalDensityCoast | true / true | final 高度 |
| server.meshTruth / meshTruthHeights | false / false | L0 不进本版 |
| server.tilesPerSecond / threads | 200 / 0 | configVersion 升级把旧值 60/2 改到此 |

## 3 相对冻结版 @777191339 的行为变化
1. 网格在原版 cutout 层后（地面/海床）与半透明层后（水面）逐像素合成：DH/原版侧墙在网格地表/海面以下不再露出；原版水下不再透出网格水面（外缘浅色带、十字格线消失——整机台架已验，WATER-0 B）。仅 meshComposite=true。
2. 曲率起点：合成帧上在 max(原版视距×16×√2, DH 远平面) 之外开始（高空地平线位置略变）。
3. 群系水色、WATER-1 海床按原版水下光照着色。
4. 夜/雨/正午白带修正；黄昏按太阳方位加权恢复冻结版亮带（V8）。
5. 取色在线程池；放入纹理/上传按帧预算（低帧率下按帧长放宽，见 §5）。
6. 服务端：最优先队列、final 高度、v7 格角采样；协议见服务端卡。
7. 新增命令：/radar_farmesh composite …、waterdiag、selfcheck、FrameTrace。
8. GL 状态恢复改为强制落到 GL（修 AFTER_LEVEL 后 DEPTH_TEST 被留关）。

## 4 阻塞项（meshComposite 改默认与出包前）
| 项 | 台架 | 状态 |
|---|---|---|
| 回退逐条强制、midframe=0 | B | b6a0f6dad 整机台架已验（七原因 [forced]、midframe 0、六回退=旧路径） |
| 海床暗面（瓦片足迹状，盖原版海底，随状态出现；efc4d81d9/b6a0f6dad 有、786a14bbb 无） | B | **已定性，非阻塞**（e6a7ae359 冷启动直达复现：diag6=网格海床，owner=原版水且无原版海床，偏置加大/yield 开关/20 s 均不变 ⇒ 是越过已加载边界、原版海床缺失处的网格海床补位；DH 海底未到时显得平。yield 开关保留默认关） |
| V8 逐像素 + 夜/正午白带 | D | fd8ad09c2：地平线以上与冻结版逐像素一致；h578 过，h200 暗>2% 1.4/1.8%（全在地平线下网格地面：岛屿/海色，§3 已列变化），**AIRC 裁：达成**（h200 地面差写进出包说明；D 补一张岛屿真实存在对照）。前次：**不过**：7b931e4bc 与 b6a0f6dad 对冻结版向阳 4/4 不过（p5 0.965–0.976，暗>2% 5.6–7.5%，背阳侧 0–9° 霾带）；读码归因 faaab531b 方位加权（非合成代码），待 AIRC/原实现定；午夜比 1.133–1.188 是否超 1.15 待裁；原实现 fd8ad09c2 放宽 sunSide（±70° 满量、120° 外 0），D 重跑中 |
| 动态：高速边加载边飞、进出世界/切维度/开关/缩放 | B | 待测 |
| 瓦片到齐时间（00173fd90 / f85da94a9 / 候选，BSL 与无光影） | B、D | 台架B 无光影：00173fd90 121 s / f85da94a9 94 s / 73f7cd450 68 s / 786a14bbb 41 s / **b6a0f6dad 15 s（首次取样即 1215/1215/1215）**；00173fd90 复跑排除顺序/缓存效应待做；BSL 待 D |
| G/W 后 GL 状态与网格关逐项一致 | D | 待测 |
| 整包 reobfJar + 冒烟 | B | b6a0f6dad 编译通过（de3acb6a…a4b41e0f，sealCores）；海床被盖 786a14bbb 上默认/topface/topbias 均未复现 |

## 5 低帧率放入吞吐（读码推断，待台架实测每片耗时 c）
预算：帧 <50 ms 时 = max(0.375, 1.5 − 本帧已花) ms（与旧版逐位同）；帧 ≥50 ms 时 = clamp(帧长×1%, 1.5, 4) ms，不再扣已花。放入与上传共用预算，每帧至少各 1 片。每秒可放入片数 ≈ fps × max(1, ⌊预算/c⌋)（上限，未扣上传）：

| fps | 预算 ms | c=0.05 ms | c=0.2 ms | c=1 ms |
|---|---|---|---|---|
| 1 | 4.0 | 79 | 19 | 4 |
| 5 | 2.0 | 195 | 45 | 10 |
| 10 | 1.5 | 290 | 70 | 10 |
| 20 | 1.5 | 580 | 140 | 20 |
| 60 | 1.5（最坏 0.375） | 1740（最坏 420） | 420（最坏 60） | 60 |

结论：守 4 ms/帧时，c≥0.2 ms（llvmpipe 量级）在 ≤10 fps 下达不到 200 片/s，正常帧率下"本帧已花多"时也可低到 60 片/s。根治需降 c（同档多片合批上传，水色会话承接）与放入顺序按需要程度（wanted 近档先于替身，水色会话承接）；是否在 <20 fps 时放宽 4 ms，请 AIRC 定。

## 5.1 AIRC 复审 754b023ca 非阻断项（读码，水色会话顺手处理 / 台架记录）
1. need() 只在入队时算：rings 换 wanted 后 TO_PUT 优先级不更新（高速时替身转正仍排后）——每次换 wanted 重算或出队复核（水色）。
2. meshBatchUpload=false 时 put() 内即时 flush，upload() 末尾 flush 返回 0，FrameClock.uploaded 丢字节——对照前修（水色）。
3. <50 ms 帧上限可由"1.5 ms−已花"抬到 2 ms（默认开）：60 fps 的 P1/P2 须在台架B 用 754b023ca 重测，不沿用旧数。
4. flush 在预算循环外：台架D 报 flush 单次最长耗时。
5. putCost 测得前沿用旧预算：冷启动第一帧行为如实记。

## 5.2 运行待验（出包说明须逐条列出）
- P1/P2（60 fps 卡顿）两段：①台架（llvmpipe）给各段每帧 ms 上界与"0 个归因到网格的 >100 ms 尖峰"，数据只作归因、不可外推；②真 GPU 数字由用户装上 0.1.6.9 后 `/radar_farmesh selfcheck` 回传（不为此单发测试包）。
- 台架B llvmpipe 冷到齐：put 5.897 ms/片（含 flush 分摊）、18 flushes/400 uploads 23.4 MB；selfcheck watch 静止帧中位 891 ms，本模块渲染线程 p50 183 / p99 242 ms，client tick p99 1.89 ms（软件光栅，仅归因）。
- 其余见 §4 阻塞项与各台架报告。

## 6 线二（0.1.6.9 扩大范围，AIRC 11-25：各自开关默认关，过门槛才改默认）
| 项 | 归属 | 状态 |
|---|---|---|
| 光影下画网格 | 合成会话 | 已在候选（meshWithShaders=after + meshComposite），台架D BSL 第一组待出 |
| 水面光学 / AO | 水色 | 代码在候选，开关 meshWaterOptics / meshArtAo 默认关 |
| 远云 | 原实现 | f26256385 已合（786a14bbb），meshClouds 默认关；合成路径在 W 遍按合成深度遮挡 |
| DH 数据 L1 | 水色 | 适配器在，未接线 |
| 真实高度落盘 | 服务端 | 9859a528f 在候选，默认关 |
| 自适应三角化 | 服务端 + 新会话 | 604ed8435（**dh_ground 协议 7→8**，meshAdaptive 默认关）未并入本轮；并入时六文件整体取，双端同 jar、全退再进 |

## 候选提交
- **拟锁定 `d4fd3c865`**（待 AIRC 批）= e6a7ae359 + 光影路径 prime 改开关 `composite packprime` 默认关（台架D b8402：BSL+after+meshComposite 时 prime 后无网格片元，根因待验；读码推断空深度非精确 1.0，开关开时 1e-5 内视为空）。无光影路径不变。
- **锁定候选（AIRC 11-25）：`e6a7ae359`**（= b33ddf1d9 + 天空 fd8ad09c2 + composite yield 开关默认关；台架B jar 0802077d…04cf2ea2）。回退/动态在默认配置下验。
- **候选锁定版：`b33ddf1d9`**（= 46d45a3fa + 水色 e7cf518af：换 wanted 后 TO_PUT 重排、合批关时上传字节计数；46d45a3fa 为 = 754b023ca + 慢帧下限恢复在配额之前，部件上传也用；754b023ca 为 = 5b7f40bef + 水色 9312070c0 按需放入/到片率配额/合批上传，meshPutQuota/meshBatchUpload 默认开；预算统一为一套：旧下限经 quota 抬升，上限 <50 ms 2 ms、≥50 ms clamp(中位数×2%,4,20) ms）。此前锁定 `5b7f40bef`（AIRC 读码复审通过：远云两条阻断解除——meshClouds=false 时云影与 7b931e4bc 逐字相同；云顶点经 ModelViewMat）。`786a14bbb` 上已开跑的到齐时间与海床三张结论沿用（不涉云影）；回退逐条、动态 a/b、V8（meshClouds=false）在 5b7f40bef 上做。
- 已编译成功（台架B，reobfJar+sealCores，0 编译错误，BENCHKEY 不可部署）：`73f7cd450`（306ff26d…）、`f85da94a9`（c36a2563…）、`7b931e4bc`（c95896b7…）、**`786a14bbb`（620ab59d…ea9569e7）** — 编译通过，运行待验
