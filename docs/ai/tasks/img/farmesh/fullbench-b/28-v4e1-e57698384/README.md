# 台架B · V4e.1 feat/farmesh-atmosphere-v4 代码提交 e57698384 BSL 黄昏（冻结时间）
整机台架已验（llvmpipe）。旧配置 + BSL 8.4.02.2，同机位 3860.5,160,-767.5 yaw90 pitch4，time 12500。
- Java 编译 0 错误，SHA-256 536238c1…b3be0c4c83（BENCHKEY）。GLSL 无编译/链接报错；GL debug 0；159 帧，0 releases；FAR-MESH on，1101/1101/1101。
- 第一次运行作废（目录 ../28-v4e1-e57698384-INVALID-dh-disabled）：大岛核对后 DistantHorizons.toml 的 rendererMode 还是 DISABLED，status 显示 "depth scene only (no DH depth texture) … geometric fallback"。改回 DEFAULT 后重跑。
- status 原文："with the shader pack: after its composite (clouds blend, depth scene+DH, guide pack DH planes [14.682967, 6516.6963], V4e.1 mesh-water tag / DH dual-depth candidate (scene geometric; not material ID) / scene depthtex1 candidate / hybrid true / atmosphere on / regional true / seam guard true / full-res seam true / geometry AB false / debug 0, Iris write lock lifted, light: sun up 0.08, day 0.92, warm 0.90, sky from 8 of 8 places), 159 frames, 159 depth copies, 0 shadow-pass skips, 0 releases"
- 跳变（V4c / V4d / V4e.1）：x=700 5.0 / 4.7 / 3.0；x=1000 7.3 / 8.7 / 5.3；x=1150 23.0 / 29.0 / 29.0。
- 平均色（V4e.1 / 同帧关网格）：台地山 206,129,58 / 208,129,58；树丛 236,168,78 / 236,167,77；橙区 205,127,62 / 204,127,61。三项全部一致。
- "tiles coloured and waiting" WARN 条数：本次 0；V4d 2；V4c 0；作废那次 2。
- 肉眼（edge-V4c-V4d-V4e1.png，下栏）：阶梯轮廓基本看不出，右段那条浅色细边也没了，树丛周围没有亮边。x=1150 的 29 来自海面本身的明暗过渡，图上已不是台阶。
