# PR26/R8 画面抽查

本轮候选截图：20261205-192501-candidate-5af6e，共19张。基线复用同日上一组Av（同R4 jar、DH2.4.5、同视觉探针、同新世界seed与画面设置）；不是本轮新增基线画面轮，也不是像素级对齐实验。两者均未计入六轮性能成绩。

人工查看phase-3、phase-4、landing-950：候选可见海面与岛屿；最终水面附近冰山、岸线、树木及近景方块清楚可见。没有在这些可见区域发现新增的大面积露空；海面分界仍存在，未宣称旧接缝已修。高空phase-4大部分地面被云挡住，不能证明遮挡区完整。候选截图的gl字段均为0，仍不等于全部渲染路径无缺陷。

phase-3两侧均约20m/s，记录位置差约0.05格；phase-4候选约213.00m/s、基线213.44m/s，位置差约2.22格；landing-950位置差约0.71格，速度均接近静止。相机姿态略有差别，PNG截图和元数据存在帧内时差。屏幕左上角FPS属于截图轮，不能用来覆盖主报告成绩。

候选截图轮END并保存后存在已退出主线程的JVM残留，已按授权清理；不是自然退出。正式包未动。区块补齐速度看性能轮chunk-client.csv，截图不用于精确恢复耗时。

## 第一次加速前

基线：

![R4 phase-3](baseline-visual/images/phase-3.png)

候选：

![R8 phase-3](visual/images/phase-3.png)

## 第一次加速后

基线：

![R4 phase-4](baseline-visual/images/phase-4.png)

候选：

![R8 phase-4](visual/images/phase-4.png)

## 水面附近恢复后

基线：

![R4 landing-950](baseline-visual/images/landing-950.png)

候选：

![R8 landing-950](visual/images/landing-950.png)
