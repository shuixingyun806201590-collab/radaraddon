# 台架B · 合线门禁 test/opt-merge-candidate@5ab0650a9 对 release/0.1.6.9-20261125@44085d449
整机台架已验（llvmpipe）。时间冻结在 6000，机位 3860.5,160,-767.5 yaw90 pitch4，DH DEFAULT，RD 8，F1 隐藏 HUD，配置为旧配置迁移后的默认。
1. 编译：候选 0 错误（reobfJar+sealCores，SHA-256 dd9482a2…baf1196）；基线 SHA c6b5084d…eec30a。
2. 无光影，候选对基线（gate-noshader-base-cand-diff-and-bsl.png：上左基线，上右候选，中间差 ×8，下为 BSL 候选）：
   - 天空（行 0–279）、霾带（行 280–344）、近景（行 420–719）最大差 ≤4，差值大于 8 的像素 0。
   - 远景网格带（行 345–419）差值大于 8 的像素 6951，最大 140：集中在 DH/网格阶梯交界那一条线上，外加远海水面纹理的细碎差。
   - 没有做基线对基线的重复拍摄，所以不能排除是 DH 加载状态不同造成的。
   - 候选 status 两次读数：stale scene skips 0 → 0；tier draws/applies last frame 412/18 → 412/18；cloud VBO hits/builds/streamed 414/1/4 → 478/1/4。
   - 基线 status 里没有这三项。
3. BSL，候选：
   - 网格画出：draw calls 206，wanted/come/live 1101/1101/1101。
   - stale scene skips 0 → 0，不增长；tier draws/applies 206/9；cloud VBO 0/0/0（光影下云不走 VBO 路径）。
   - GLSL 无报错。
- 三次运行：GL debug 0；"tiles coloured and waiting" 0；FAR-MESH 无新增 ERROR/WARN。
  - 日志里匹配 "GL error" 的 1 行是 DH 的 INFO "Creating GLProxy… If this is the last message you see there must have been an OpenGL error"，三次都有，不是错误。
  - 异常相关行三次都是 4250 行，相同，来自其他模组。

## 补拍：基线对基线、候选关"每档一次 apply"（-Dradar.farmesh.opt.noTierBatch=true）
| 对比（都对基线第 1 次） | 远景网格带行 345–419：差值大于 8 的像素 / 最大差 | 差值大于 60 的像素 |
|---|---|---|
| 候选 | 6951 / 140 | 44 |
| 基线第 2 次 | 2136 / 64 | 4 |
| 候选 noTierBatch | 4685 / 139 | 44 |

- noTierBatch 时 status 为 tier draws/applies 412/412（开 tier batch 时 412/18），stale scene skips 0。
- 三张差图（farband-diff-cand-base2-ntb-vs-base.png，上 → 下：候选、基线第 2 次、候选 noTierBatch）都是同一种形态：DH/网格阶梯交界线上的亮段，加远海水面细碎差。基线对基线也有交界线段，只是更少。
- 候选关不关 tier batch，差值大于 60 的像素都是 44。所以差异**不是**"每档只 apply 一次"造成的。
- 倾向于交界线位置随 DH 加载状态逐次变化；但候选的最大差（140）高于这一次基线对基线（64），只有一次重复，不能完全排除候选其他改动的影响。
- 基线第 2 次在远景带以外差值大于 8 的像素 15241（最大 181），是近处区块加载不同。
