# 台架B · 11416657e BSL 黄昏快测（阶梯边界模糊）
整机台架已验（llvmpipe）。旧配置 + BSL 8.4.02.2，同机位 3860.5,160,-767.5 yaw90 pitch4，time 12500，tp 后 75 s 截图。
- 编译 0 错误，SHA-256 e32301f0…a68bdfc9（BENCHKEY）。
- GLSL：日志中没有 far-mesh composite program 编译/链接报错（log-shader-errors-strict.txt 为空）；FAR-MESH on，1101/1101/1101，after its composite 124 帧，0 releases，GL debug 0。
- 效果：与 66265aa22 同机位逐像素比，变化大于 8 级的只有 2152 像素，且散在全图（云/水面动画）。x=1000 处阶梯交界的最大纵向跳变从 44.7 降到 41.3，**肉眼看不出模糊带**（edge-66265-vs-11416.png，上 66265，下 11416）。
