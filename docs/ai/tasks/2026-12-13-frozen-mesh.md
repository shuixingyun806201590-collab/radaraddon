# 残骸静态网格和帧采样

Owner Codex，2026-12-13。integrate-track-20261213，海猴 4ac0291c3，SHA256 ed429681e2ffc7d28b68f0d73dd4c5337fd9395a34a4f014a9d1e9f14792ad14。离线 reobfJar、sealCores、ZIP、版本、着色器资源和安装哈希通过。旧包 D:/CodexBuilds/releases/frozen-4ac0291c3/previous-6c700ae42-early-warning-0.1.7.0.jar。客户端改动，未部署专服。

[N 报告](https://spark.lucko.me/NdWoeq7Gud) 识别到残骸重复编码。仅冻结静态方块绘制，保留方块实体单独渲染，保留 Copycat 数据、动画纹理激活与光照。Embeddium、标准格式、未开光影、至少 8 格且无特殊或透明层时尝试捕获。标准主缓冲 cutout 批次至少 256 顶点才尝试显存常驻，限 32 MiB，其他合格批次用 CPU，资源重载或卸载世界后清理。-Dradaraddon.disableFrozenGpu=true 关闭显存路径，-Dradaraddon.disableFrozenBlocks=true 关闭整个缓存。实机仍需核查贴图、遮挡与光影切换。

每个可用部件前 36 次绘制交替原路径与缓存，丢弃 6 次预热，各取 15 次中位数。[FrozenMesh] 给出单部件提交耗时、烘焙成本和最后一次缓存绘制是否用了 GPU。日志并非 GPU 完成时间。[FrameCost] 每连续 10 秒活跃游戏打印一条，p95Ms 上限 1000，内置服最长 tick，命名动态上传与映射页提交分别记录，未含静态一次上传。-Dradaraddon.disableFrameCostLog=true 关闭窗口日志。

## 复测

tools/ai/frozen_mesh 下的替身仅供隔离测试，不能放到游戏类路径。javac -proc:none 编译该目录全部 Java 和生产 FrozenVertices 到临时目录。类路径需 Embeddium 0.3.31、JOML 1.10.5、LWJGL 3.3.1、Forge 47.2.0 mapped official jar。启动时临时目录放第一项，java.library.path 使用整合包 natives。运行 Bench，另运行 java -Dquads=2048 GraphicsBench 游戏原版jar路径 frozen_blocks.vsh路径，使用本地原版 shader 引用与实际 Embeddium 编码器。LWJGL 报 JNI 版本提示，未出现 GL 错误。

RTX 5060 Laptop，固定几何、动态姿态与光照、128×128 隐藏窗口光栅，16 帧像素逐通道相同。预热 5 轮，21 轮各绘制 100 次、轮末 glFinish，以下为每次中位纳秒。未计一次烘焙、Minecraft 状态切换、方块实体和其他绘制，不能外推 FPS。

|四边形|逐帧编码上传|常驻|倍数|
|---|---|---|---|
|128|7916|2959|2.68|
|512|25777|3140|8.21|
|1024|46379|3389|13.69|
|2048|244067|4653|52.45|

纯 CPU 编码对照 2048 面仅约 1.1 倍。未证明整帧或所有模型达 5 倍。
