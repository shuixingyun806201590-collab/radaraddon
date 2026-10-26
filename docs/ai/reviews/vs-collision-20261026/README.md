# VS 2.3 原生碰撞证据

任务：[2026-10-26 VS互卡修补](../../tasks/2026-10-26-vs-collision-lod.md)。这是合成形状的真实 native 实验，不是原游戏存档验收。

- [完整结果与依赖SHA256](results.json)、[紧凑CSV](results.csv)。`PASS17`包含预期复现的旧版缺陷。
- [低预算空壳对照](11_4096_32_16_128_hollow_15.txt)、[65536空壳对照](14_65536_32_16_128_hollow_15.txt)、[冻结后升预算恢复](15_4096_32_16_128_hollow_15_65536.txt)。
- 原始日志中的`frozenAt`：JNI报告精确初始位置和零速度，且持续外力不能分开。没有Java替换状态兜底。

## 复现

Windows / Java17 / Python3：

```powershell
python tools/ai/test_vs23_native_collision.py --runtime '<整合包目录>' --output '<独立临时目录>' --jdk '<JDK17目录>'
```

`--case 15`只跑已冻后恢复。读取安装版VS2.3.0-beta.10/KotlinForForge4.11.0、Minecraft libraries里的JOML1.10.5/fastutil8.5.9；仅将本地jar自带的DLL和joml-primitives提取到临时目录。不下载、不启动Minecraft、不修改游戏或存档。仓库只保存自己写的`NativeProbe.java`和runner，不上传依赖或反编译产物。

## 构造和计时边界

两动态体素船，标准方块形状由VS自身生成。实心或1格厚封闭空壳，尺寸W×H×L。双船总方块数见CSV；空壳仍用外接实心盒的质量与惯量。

初始相向速度各2格/秒。轴对齐表面间距2格；斜碰B偏航15°，沿X的AABB间距2格（32×16×128中心距50.019232，64×32×128中心距81.474045）。每物理拍dt=0.025，16子步、4迭代、Gauss-Seidel、最大去穿透速度5，和安装配置相同。无重力/流体、恢复系数0、摩擦0.5；第201拍起双方加1格/秒²的外向力。恢复例同拍只将预算4096改65536，不改任何刚体状态。

`world.preStep → island.preStep → 16×subStep(dt/16,i/16) → island.postStep → world.postStep`逐字节码核对生产路径。`getPoseVel`每次直接JNI读取。

400物理拍为10秒模拟。计时只含step/读取/诊断输出循环，不含JVM/DLL加载、创建和烘焙；未预热。17例各自进程、依次串行，island在Java主线程顺序执行；不推断native内部线程。耗时不是服务器MSPT/FPS，也不是性能倍数。尚未覆盖水、地形、控制学约束和实际存档。
