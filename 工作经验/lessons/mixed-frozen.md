# 混合材质的残骸绘制

海猴 bff6ad86d601，farmesh-flight-1797184583727，3356 帧 54 FPS，1% low 13.4。32 个 >50ms 帧中 28 个有 GC，渲染线程约 319 MB/s 分配，不能归到单个模组。latest.log 8506–8539 等显示 3 个 11 格部件缓存，6 个 61–138 格部件整件回退；最重 10 秒窗口每帧 7538 微秒。旧日志没记具体退回分支。

c21a39eb2d60 对已知层分开捕获，不透明走原 GPU 常驻条件，透明回送普通排序缓冲。未知层整格回退且预检先于写入。默认取消前 36 次交替，-Dradaraddon.compareFrozenBlocks=true 恢复。看 [FrozenMesh] cachedModels、fallbackModels、liveCells、translucentVertices 和 [FrameCost] largeStreams。保留光影回退。

python tools/ai/check_mixed_frozen.py 使用真实烘焙控制流与合成渲染替身，检查顺序、异常清理等。QuadStreamCheck 的 RTX 5060 6 组 32x32 像素检查通过。游戏 JRE21 + LWJGL 3.3.1 有 JNI 警告，GL 错误 0。82000 顶点中位耗时 1813850→1464925 ns，26/112 次回退。AMD 核显能过像素但不支持项目指定上传路径的性能测试。GraphicsBench 2048 面，最大通道差 0。仅合成场景，不能推断整帧倍率。

整包 reobfJar、sealCores、ZIP 和类标记通过，C:/Users/3k9s/.codex/releases/c21a39eb2d60/early-warning-0.1.7.0.jar，SHA256 4ed2f976e5a355e5f27e888257865388f48923e16d66b7a1fff9007b00114f32。客户端运行中，原档未验。
