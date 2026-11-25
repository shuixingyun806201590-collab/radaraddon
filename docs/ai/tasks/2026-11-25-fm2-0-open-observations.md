# FM2-0 整机台架：开放观察（11-25）

执行：Claude（实现会话）· 审查：AIRC · 来源：`docs/ai/tasks/img/farmesh/fm20/`（整机台架，llvmpipe，约 1 fps，stationary）。以下都是现象，**均无结论**。

## O1：一个方向长期没有 DH LOD
- 现象：fb 世界，位置 -200,191,-600。预热约 30 分钟（网格关）后，北、东、西三个方向都有 DH LOD；南（出生朝向、坐标原点一侧）始终空。
- F3：World Gen Done 661→5277，Active 7/16；LOD Builder Done 停在 4213；Update Propagator 停在 109。DH 日志无 ERROR。
- 证据：prewarm-dirs-N-E-W.png、prewarm-south-f3.png。
- 用户相关配置：distantGeneratorMode=FEATURES、generatorPlan=SURFACE_THEN_CHUNKS、numberOfThreads=16、pauseIfMovingQuickly=true、limitIfServerUnhealthy=true。radaraddon-dh.toml 为 manage=true（DhCompanion 在服务端忙时会减少 DH 线程）。
- 可能与用户所说的"DH 只有零星段"有关，待查。归覆盖/侧墙线（FM2-3b），复现条件见 README。

## O2：原版加载区内的黑色方洞
- 网格关（预热、A 组）时也出现，不是 FAR-MESH 造成的。确认后转集成会话。

## O3：加载区边界的细白线
- 出现在 B 组（DH + 网格）结束画面 B-end-view-north.png。
- 待查是否与网格的 DH 第二遍或亮带有关：需要做网格开/关同机位对照。

## 偏差
canary `mixin.chunk.replace_streams=false`；-Xmx6G；BSL 用 v8.4.02.2 代替；jar 为 bench-key，不可部署。
