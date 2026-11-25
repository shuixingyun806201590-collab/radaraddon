# 台架B · V4c Hybrid feat/farmesh-atmosphere-v4 代码提交 76647e4ae BSL 黄昏 + 正午（冻结时间）
整机台架已验（llvmpipe）。旧配置 + BSL 8.4.02.2，同机位 3860.5,160,-767.5 yaw90 pitch4，time 12500 / 6000。
- Java 编译 0 错误，SHA-256 3d22017d…2e7882fb6b23c（BENCHKEY）。GLSL 无编译/链接报错；GL debug 0；160 帧，0 releases；FAR-MESH on，1101/1101/1101。
  - 日志里匹配到 "translucent" 的唯一一行是原版 ShaderInstance 的 "rendertype_entity_translucent_emissive could not find sampler named Sampler2"，与本模组无关。
- status 原文："with the shader pack: after its composite (clouds blend, depth scene+DH, guide pack DH planes [14.682967, 6516.6963], V4c mesh-water tag / DH dual-depth candidate (scene geometric; not material ID) / scene depthtex1 candidate / hybrid true / atmosphere on / geometry AB false / debug 0, Iris write lock lifted, light: sun up 0.08, day 0.92, warm 0.90, sky from 8 of 8 places), 160 frames, 160 depth copies, 0 shadow-pass skips, 0 releases"
- 跳变（66265 / acd5a / V3 / V3.2 / V4b / V4c）：
  - x=700：3.0 / 3.3 / 2.7 / 3.3 / 4.0 / 5.0
  - x=1000：44.7 / 6.3 / 13.3 / 4.3 / 9.3 / 7.3
  - x=1150：38.0 / 17.0 / 19.3 / 19.7 / 28.3 / 23.0
- 平均色（V4c / 同帧关网格）：台地山 207,129,58 / 209,130,58；树丛 227,167,79 / 236,167,77（R −9）；橙区 205,127,62 / 204,127,61。
- 肉眼（六联图第 6 栏）：台地山清楚；橙区不暗；没有 V3.2 那种大片雾团。树丛顶上仍有一圈细浅色边，但比 V4b 淡。右段阶梯仍可辨，比 V4b 弱；左段 x≈260–500 有一片很淡的浅色过渡。
- 正午（noon-66265-vs-V4c.png）：网格海面 rows 330–380 均值 V4c 176,217,236，66265 为 181,219,235，没变样。
