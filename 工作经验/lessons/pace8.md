# 海猴 PCL GC 与大批绘制

326e89f9acf1 的 1797187656593 记录 6651 帧，最低整秒 13.9，1% Low 11.2，最长 361.85 ms。127 帧 >50 ms，87 帧有 GC，不能将重叠等同因果。16 秒附近另有首次加载和多种渲染栈，最长无 GC 321.065 ms。2198 帧 named 总量超过 4 MiB，未记录单批大小。光照峰值窗口多次未触发让步。

海猴 PCL/Setup.ini 的 VersionAdvanceJvm 虽有 ZGC，桌面 PCL 2.13.1.1 启动日志选项 4，最新游戏日志确认 G1。实例 VersionAdvanceGC:2 对应 Java 21 分代 ZGC，保留既有堆上限，输出滚动 logs/pace-gc.log。备份 PCL/HseBackups/pace-20261214/Setup.ini。独立 Java 21.0.7 启动通过，须在 PCL 重启后核实游戏收集器及 safepoint，勿把并发周期当停顿。

cace25b03306 每页 8 MiB，4 页共多 16 MiB，-Dradaraddon.smallQuadPages=true 回退。QuadStreamCheck 在 RTX 5060 Laptop 通过读回和 10 组像素，150000 顶点普通/流式中位 998500/810800 ns，流式 27/112 忙时回退，光栅丢弃微测无法证明游戏收益。LWJGL 3.3.1 在 Java21 有 JNI 版本警告。下轮看 FrameCost 的 over4MiB、namedMaxKiB、streamMaxKiB、worstFrameUploadUs，保留最差单帧、最低整秒及 1% Low。旧隔离飞行脚本依赖缺失的 D:/CodexBuilds/radar-bench-1129，不代跑玩家存档。
