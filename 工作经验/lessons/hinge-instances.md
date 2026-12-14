# 机械关节实例绘制 2026-12-15

BKUTcz7ce6 只采渲染线程。385396 ms 中 LimbHingeBaked.draw 自身 33736 ms，CranePartRenderer 下 inChild 516 ms。关节模型只随资源代际变化。默认主缓冲按连续类型最多四个一起绘制，各关节 12 个部件的三行仿射矩阵，UV2.x 编码部件，光照改用统一值。实例数组每批 2304 字节，不能等同整帧上传量。阴影、光影包、特殊缓冲和着色器不可用时保留原路径，诊断可用 radaraddon.disableHingeInstances。FrameCost 看 hingeInstances、hingeDraws 和 hingeFaces，面数包含退化三角形。检查激活、反转、缩放、多关节伸缩、资源重载和 VS 镜头。

tools/ai/limb/HingeInstancesCheck.java 用 1.20.1 client-extra.jar 和实际两种模型、着色器，AMD 610M、RTX 5060 Laptop 各回读 47808 个索引顶点，含无姿态部件，最大位置误差 4.59e-7 格以内，法向逐分量容差 0.015。Java21/LWJGL3.3.1 有 JNI 警告。未验证游戏完整渲染状态或帧率。

DhGroundNearCoverage 外圈引用最多复用一帧，仍逐帧检查高度和编译，近场 13×13 保持原逻辑。near_coverage_probe.py 195/195，CoverageReuseCheck 4096 矩形稳定调用约 85→1.2 微秒，含换序、分类变化、失效、限额失败恢复。存档保留原编码，fastIterator 和原始整数调色板减少临时对象，PaletteChurnCheck 200 万查询约 15 KiB 线程分配。

AllocationWindow 约十秒后台读取一次，记录两次均存在线程的分配量与最高线程，无法证明存活对象、泄漏或暂停归因。首窗只记基准，JVM 不支持时关闭。合入多关节 0c7d7d9226e1，已备份原包。实机复测需观察末段低帧及堆压力。

后续 42Ghwlsjg3 采样仍有 CPU 绘制，日志中 hingeInstances 为 0。JOML 的标准透视矩阵 m23 才是 -1，m32 随近远平面变化，旧门槛会拒绝常规主视角。已改并增加透视、正交和 NaN 回归。着色器能执行不能证明游戏走过该路径，仍需核对实机窗口统计。
