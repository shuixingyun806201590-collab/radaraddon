# 台架B · V3.2 feat/farmesh-guided-atmosphere@fe756dcb6 BSL 黄昏（冻结时间）
整机台架已验（llvmpipe）。旧配置 + BSL 8.4.02.2，同机位，time 12500。五联图见 ../24-v4b-f2b85bd4e/edge-66265-acd5a-V3-V32-V4b.png（第 4 栏）。
- Java 编译 0 错误，SHA-256 0ef1dcaf…c7b4d6b320（BENCHKEY）。GLSL 无编译/链接报错；GL debug 0；138 帧，0 releases；FAR-MESH on，1101/1101/1101。
- status："with the shader pack: after its composite (clouds blend, depth scene+DH, guide pack DH planes [14.682967, 6516.6963], Iris write lock lifted, light: sun up 0.08, day 0.92, warm 0.90, sky from 8 of 8 places), 138 frames, 138 depth copies, 0 shadow-pass skips, 0 releases"
- 跳变：x=700 3.3，x=1000 4.3，x=1150 19.7。
- 平均色（V3.2 / 同帧关网格）：台地山 206,129,58 / 209,131,59；树丛 221,165,80 / 236,167,77；橙区 193,126,63 / 204,127,61（R −11）。
- 肉眼：台地山轮廓清楚，不发虚。中部交界基本消失。但台地山右侧的小岛和右边树丛周围出现半透明、雾团状的过渡；交界下方橙区略发暗。
