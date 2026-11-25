# 台架B · V4b feat/farmesh-atmosphere-v4@f2b85bd4e BSL 黄昏 + 正午（冻结时间）
整机台架已验（llvmpipe）。旧配置 + BSL 8.4.02.2，同机位，time 12500 / 6000。
- Java 编译 0 错误，SHA-256 cd9061ec…8f6593054（BENCHKEY）。GLSL 无编译/链接报错（far_mesh.fsh 改动后同样无报错）；GL debug 0；152 帧，0 releases；FAR-MESH on，1101/1101/1101。
- status 原文："with the shader pack: after its composite (clouds blend, depth scene+DH, guide pack DH planes [14.682967, 6516.6963], V4b mesh-water tag / DH dual-depth candidate (scene geometric; not material ID) / one-way, Iris write lock lifted, light: sun up 0.08, day 0.92, warm 0.90, sky from 8 of 8 places), 152 frames, 152 depth copies, 0 shadow-pass skips, 0 releases"，即走的是 DH dual-depth candidate，不是 geometric fallback。
- 跳变：x=700 4.0，x=1000 9.3，x=1150 28.3。
- 平均色（V4b / 同帧关网格）：台地山 207,129,58 / 209,130,58；树丛 237,169,78 / 236,167,77；橙区 205,127,62 / 204,127,61。三项全部与关网格一致。
- 肉眼（五联图第 5 栏）：台地山、树丛清楚不发虚，没有起雾；中部交界基本融合。但右侧（x≈1000–1280）阶梯轮廓仍可见，沿交界有一条很细的浅色亮线；树丛顶上也有一圈细亮边。
- 正午（noon-66265-V4b-V4boff.png：左上 66265，右上 V4b，右下 V4b 关网格）：网格海面颜色正常，rows 330–380 均值 V4b 175,217,236，66265 为 181,219,235，没变样。
