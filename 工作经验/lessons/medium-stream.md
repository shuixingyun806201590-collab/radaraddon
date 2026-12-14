# 中型批次顶点流 2026-12-15

1797271563387 共 3195 帧，308 帧超过 100ms，224 帧的两种动态上传 CPU 计时之和超过 50ms，非 GPU 执行时间。共 431971 次普通及命名上传，流式 6 次，忙回退 0。约 880 KiB 的命名上传未到旧 1 MiB 门槛。不能由慢帧直接推断显存或驱动原因。

05defd96bfa1 从 32 KiB 起按实体、方块分开学习，保留四页非阻塞轮换和光影、堆压保护。排序使用九次的中位数及次大值，限制长尾影响。FrameCost 的 plainUs 和 namedUs 是独立路径，worstFrameUploadUs 新含普通上传，跨版不能直接对比。eligibleKiB 含 deferredHeapKiB，另看 excludedShaderOrGLKiB、mediumDraws、busy。机械臂复用矩阵，常规透视按部件外包球裁剪，外部光影跳过新增裁剪。

QuadStreamCheck 在 AMD 610M 和 RTX 5060 Laptop 各通过数据读回及 18 组像素。25024 顶点 named/stream 中位分别 307125/173562、97512/153550 ns。光栅丢弃微测，不代表游戏帧率。Java21 + LWJGL3.3.1 有 JNI 版本警告。UploadTunerCheck、StreamPagesCheck 778 条回放、HingeFacesCheck 两种关节各 506 个视野外样本通过。完整构建封存通过，正常退出游戏后 latest.log 8720 确认保存。待实机看低帧与裁剪。
