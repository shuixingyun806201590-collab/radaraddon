# 单 JAR 上传自适应

7c3658fcf4d8。DynamicVertexUpload 与 LargeQuadDraw 旧版均检查 RTX 5060 Laptop 字符串。新版不读写启动器或用户参数。在 OpenGL 4.5 核心入口可用时，静态上传、动态上传和大批四边形独立比较，按字节数量级分组。每组两路各九次，比较单位字节提交时间的中位数，至少快 8% 才切换，回退阈值为慢 5%。每 61 次复测，连续 3 次不可用则冷却。更换上下文重新学习。不等待 GPU 完成，不额外绘制。流式路径仍跳过外部光影与排序批。

可见 CPU 线程和 JVM 堆上限决定每页 2/4/8 MiB，四页总计 8/16/32 MiB，冻结网格另有同等上限。堆压力 88% 时停止新建流及新增常驻网格，低于 76% 恢复，不触发强制回收。并未探测独立显存。FrameCost 中 dynamicMask、staticMask、streamMask 的第 i 位代表从 2^(6+i) 字节起的档位是否选择候选路径。0 可能是没有样本。

UploadTunerCheck 覆盖切换、异常值、冷却、内存档位。DynamicUploadCheck 实测 RTX 5060 Laptop 的动态和静态共 320 次回读，限制 LWJGL 到 3.3 与禁用快速路径均走普通上传。QuadStreamCheck 数据回读和 10 组像素通过。Java 21 + LWJGL 3.3.1 提示 JNI 版本警告。未验证 AMD、Intel 实卡、光影、真实整场帧率。旧版 e701c4753084 在本机 PCL 重启后已读到分代 ZGC，不能推断其他玩家也使用 ZGC。
