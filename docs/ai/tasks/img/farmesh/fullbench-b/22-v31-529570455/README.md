# 台架B · test/guided-v31-review@529570455（V3.1，common 改名）BSL 黄昏

整机台架已验（llvmpipe）。旧配置 + BSL 8.4.02.2，同机位 3860.5,160,-767.5 yaw90 pitch4，time 12500，昼夜循环冻结。
- 编译 0 错误，SHA-256 e4fb7c54…6da10e（BENCHKEY）。GLSL 无任何编译/链接报错，无 "V3 edge MRT unavailable"；GL debug 0；after its composite 158 帧，0 releases；FAR-MESH on，1101/1101/1101。
- status 原文："with the shader pack: after its composite (clouds blend, depth scene+DH, guide pack DH planes [14.682967, 6516.6963], Iris write lock lifted, light: sun up 0.08, day 0.92, warm 0.90, sky from 8 of 8 places), 158 frames, 158 depth copies, 0 shadow-pass skips, 0 releases"。
- 跳变（66265 / acd5a / V3 / V3.1）：x=700 3.0 / 3.3 / 2.7 / 3.7；x=1000 44.7 / 6.3 / 13.3 / 5.0；x=1150 38.0 / 17.0 / 19.3 / 18.7。
- 平均色（V3.1 / 同帧关网格）：台地山 202,136,64 / 209,130,58；树丛 228,174,84 / 236,167,77；橙区 204,128,62 / 204,127,61。
- 四联图 edge-66265-acd5a-V3-V31.png（下栏 V3.1）：交界台阶几乎看不出；但整条带变得雾蒙蒙，台地山与右侧树丛轮廓发虚、像半透明，远处小岛也被雾化。平均色只偏了一点，"虚化"在均值里看不出来。
