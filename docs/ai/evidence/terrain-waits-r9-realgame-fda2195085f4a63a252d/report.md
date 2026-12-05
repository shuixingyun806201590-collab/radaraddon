# DH 普通飞行实机对照

**结论：本轮未证明稳定收益，不合线、不替换正式包。** [长帧分析、退出记录与下一轮方向](review.md)。

A 为原版 DH，B 为跳过无监听器事件派发的候选。六个性能航次以同序号配对；画面另跑两个航次。

| 航次 | 全程 1% low | 加速段 1% low | >50 ms 帧 / 总帧 | 最长帧 ms | 含 Flywheel 等待的长帧 | 含分配等待的长帧 | 落地补齐 13 圈 s | 末次缺块 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| A1 | 36.07 | 33.81 | 3 / 13634 | 60.27 | 0 | 2 | 6.948 | 0 |
| B1 | 36.22 | 33.91 | 5 / 13677 | 63.67 | 1 | 2 | 6.945 | 0 |
| A2 | 41.06 | 35.81 | 0 / 13964 | 44.08 | 0 | 0 | 6.900 | 0 |
| B2 | 33.94 | 32.32 | 7 / 13680 | 105.08 | 1 | 3 | 6.498 | 0 |
| A3 | 37.94 | 30.88 | 4 / 13922 | 80.81 | 0 | 1 | 6.602 | 0 |
| B3 | 36.60 | 33.73 | 1 / 13539 | 51.43 | 0 | 0 | 6.805 | 0 |

| 成对变化 | 改善 | 持平 | 变差 |
|---|---:|---:|---:|
| 全程 1% low | 1 | 0 | 2 |
| 加速段 1% low | 2 | 0 | 1 |
| 超过 50 ms 帧数 | 1 | 0 | 2 |
| 含分配等待的长帧数 | 1 | 1 | 1 |

已保存 19 对按航段及截图编号配对的原图。原图用于检查缺地形、海面和地平线。图像张数不用于判断画质。

等待事件沿用 R8 的 10 ms 采集门槛。同一长帧可包含多个线程同时等待。完整 JFR、逐帧和区块原始数据可用于逐项复核。

comparison.json 保留有效样本数、各航段前方缺块、13 圈与 14 圈恢复状态、各轮模组指纹以及原图索引。

截图时记录到的非零 GL 错误数为 0。已抽查 phase-3 与 landing-950，两侧未见候选新增的大面积缺失；其余画面未逐项验收。详见[复核结论与后续方向](review.md)。

| 截图 | 原版 | 候选 | 位置差（格） | 偏航差（度） | 俯仰差（度） |
|---|---|---|---:|---:|---:|
| phase-0.png | [A](visual/Av/phase-0.png) | [B](visual/Bv/phase-0.png) | 2.22 | 0.00 | 0.00 |
| phase-1.png | [A](visual/Av/phase-1.png) | [B](visual/Bv/phase-1.png) | 0.36 | 0.96 | -0.56 |
| phase-2.png | [A](visual/Av/phase-2.png) | [B](visual/Bv/phase-2.png) | 0.55 | 0.84 | -0.07 |
| phase-3.png | [A](visual/Av/phase-3.png) | [B](visual/Bv/phase-3.png) | 0.09 | 0.84 | -0.07 |
| phase-4.png | [A](visual/Av/phase-4.png) | [B](visual/Bv/phase-4.png) | 5.28 | 1.30 | 0.36 |
| phase-5.png | [A](visual/Av/phase-5.png) | [B](visual/Bv/phase-5.png) | 2.00 | 1.30 | 0.36 |
| phase-6.png | [A](visual/Av/phase-6.png) | [B](visual/Bv/phase-6.png) | 0.40 | 1.70 | -0.32 |
| phase-7.png | [A](visual/Av/phase-7.png) | [B](visual/Bv/phase-7.png) | 0.87 | 1.70 | -0.32 |
| phase-8.png | [A](visual/Av/phase-8.png) | [B](visual/Bv/phase-8.png) | 7.06 | 1.47 | 0.06 |
| phase-9.png | [A](visual/Av/phase-9.png) | [B](visual/Bv/phase-9.png) | 3.09 | 1.47 | 0.06 |
| landing-1.png | [A](visual/Av/landing-1.png) | [B](visual/Bv/landing-1.png) | 11.74 | 1.47 | 0.06 |
| landing-20.png | [A](visual/Av/landing-20.png) | [B](visual/Bv/landing-20.png) | 6.35 | 1.47 | 0.06 |
| landing-60.png | [A](visual/Av/landing-60.png) | [B](visual/Bv/landing-60.png) | 6.41 | 1.47 | 0.06 |
| landing-120.png | [A](visual/Av/landing-120.png) | [B](visual/Bv/landing-120.png) | 6.42 | 1.47 | 0.06 |
| landing-240.png | [A](visual/Av/landing-240.png) | [B](visual/Bv/landing-240.png) | 8.68 | 1.47 | 0.06 |
| landing-400.png | [A](visual/Av/landing-400.png) | [B](visual/Bv/landing-400.png) | 5.69 | 1.47 | 0.06 |
| landing-600.png | [A](visual/Av/landing-600.png) | [B](visual/Bv/landing-600.png) | 5.58 | 1.47 | 0.06 |
| landing-800.png | [A](visual/Av/landing-800.png) | [B](visual/Bv/landing-800.png) | 5.54 | 1.47 | 0.06 |
| landing-950.png | [A](visual/Av/landing-950.png) | [B](visual/Bv/landing-950.png) | 5.53 | 1.47 | 0.06 |
