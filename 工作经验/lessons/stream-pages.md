# 四页轮转慢帧

运行包 60208edd7999 包含 385f5e9。farmesh-flight-1797191243733 8319 帧，60.2 FPS，最低整秒 12.7，1% Low 11.1，最慢 353.45 ms。166 帧超过 50 ms，113 帧发生 GC。47.6 秒附近包含类加载、Mixin 和模型建造。spark 5OUgVw1JvF 只有 Render thread，glNamedBufferData 自耗时 8.21%，不能代表所有线程。PCL 进程早于设置修改且沿用 G1，正常退出重启后须看新进程参数。

末尾 778 帧都是一次 4624128 字节流上传，按顺序模四，中位 8.82/8.84/0.53/0.52 ms。旧样本没有页号，不能直接确定物理页。e701c4753084 只统计 memCopy，自身超过 0.75 ns/B 且连续 3 次，暂停该页 30 秒。跳过未就绪页，保留旧 fence，全部不可用时在原路径绘制。-Dradaraddon.disablePagePacing=true 关闭慢页判断。FrameCost 的 pageUs 为每页复制平均微秒，-1 无样本。parkedMask 为页位图，avoidedFallback 为有绕页且需回退的次数。

StreamPagesCheck Java 17 -ea 读取该 CSV，按原始观测顺序第 13 次标出两个相位，不模拟替代耗时。RTX 5060 Laptop 上 QuadStreamCheck 常规与临时注入两页停用均通过读回及各 10 组像素检查，后者 150000 顶点压测 53/112 回退。LWJGL 3.3.1 启动有 JNI 版本警告。实机关注回退后 namedUs 和低帧，不能将回放写成性能收益。
