# 台架B · V4f feat/farmesh-atmosphere-v4@0e9e96467 BSL 黄昏 A/B 与多尺度量测
整机台架已验（llvmpipe）。旧配置 + BSL 8.4.02.2，同机位 3860.5,160,-767.5 yaw90 pitch4，time 12500，昼夜冻结，F1 隐藏 HUD/聊天，RD 8，进世界并 tp 后等 90 s。
- 第一次运行作废（INVALID-noon-time-not-frozen/）：gamerule 与 time 命令三次重试都没落地，画面是正午且时间在走。重跑时这两条命令改为循环到成功为止。
- 测试脚本：test_farmesh_atmosphere_v4f_gl.py、test_farmesh_atmosphere_v4f_land.py 全 PASS。
- 编译 0 错误，SHA-256 67375eaae8d481837ca8e01f8b50820bff7dd760bb8bf81e63dfce3d30f80cb7（BENCHKEY）。
- GLSL 无报错；GL debug 0；186 帧，0 releases；"tiles coloured and waiting" WARN 1 条（作废那次 2 条）。
- status 原文："with the shader pack: after its composite (clouds blend, depth scene+DH, guide pack DH planes [14.682967, 6516.6963], V4f mesh-water tag / DH dual-depth candidate (scene geometric; not material ID) / scene depthtex1 candidate / hybrid true / atmosphere on / regional true / seam guard true / full-res seam true / land field current field generated / geometry AB false / debug 0, Iris write lock lifted, light: sun up 0.08, day 0.92, warm 0.90, sky from 8 of 8 places), 186 frames, 186 depth copies, 0 shadow-pass skips, 0 releases"
- /radar_farmesh atmosphere 输出和每条切换命令的回执见 b-bsl-packconfig/atmosphere-cmd.txt、cmds.txt。
- 拍摄顺序：A1（land false）→ B（land true）→ A2（land false）→ land true 后 debug 1 / 2 / 16 → debug 0 → reset。每次切换后等 15 s 再截图。

## 量测（measure/，measure_farmesh_seams.py，--owner debug1 --water debug2 --land debug16 --regions measure/regions.json）
regions：left_mesa [195,380,275,455]；right_trees_islet [750,385,920,435]；mid_seam [430,345,820,420]；right_seam [940,360,1280,450]。

| 对 | water excess p95 A / B | paired B−A p95 | water 多尺度去趋势 B−A p95（4 / 16 / 48 px） | all_pack fraction_gt_3 | protected_sky_near fraction_gt_3 | mesh_land fraction_gt_3 |
|---|---|---|---|---|---|---|
| A1 对 A2（噪声） | 1.42 / 2.70 | 1.95 | 3.85 / 1.18 / 5.02 | 0.066 | 0.788 | 0.000 |
| A1 对 B | 1.42 / 1.56 | 0.86 | 2.86 / 1.64 / 9.87 | 0.050 | 0.767 | 0.530 |
| A2 对 B | 2.70 / 1.56 | 0.89 | 3.84 / 4.48 / 9.33 | 0.045 | 0.749 | 0.529 |

- label_counts（三组相同）：0:0，1:52762，2:224756，3:5287，4:193743，5:425817，6:19235；conflicting_pack_candidates 509。
- land_seam 在所有区域 n=0，没有可评分的陆地接缝像素。right_trees_islet 区域 water 也是 None。
- **结论：水面接缝与包像素这几项，A1 对 A2 的噪声和 A 对 B 同量级，无法判定**：protected_sky_near 约 0.77–0.79（BSL 云在冻结时间下仍在动），all_pack 0.045–0.066。
  - 唯一明确的差别是 mesh_land：噪声 0.000，A 对 B 约 0.53，即 land 场确实改动了网格陆地像素。
- 三联图 edge-V4e1-V4fA-V4fB.png（V4e.1 / V4f land false / V4f land true）：
  - 两个 V4f 中段和右段都看不出阶梯。
  - x=1150 跳变：V4e.1 29.0，A 7.0，B 5.0。
  - 台地山、树丛、橙区平均色三者与关网格一致。
  - 注意：V4f 这次 DH 加载得更完整，右侧长岛由 DH 画出，所以与 V4e.1 的场景不完全相同。
