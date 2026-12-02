# 凝结云动画连续性回归

本目录检查飞机凝结云 `client/vapor` 的动画时间与输出几何，不是天空体积云 `dhground/client/cloud`。

## 主回归：实际 Java 时间和粒子顶点

在仓库根目录运行：

```bash
python tools/ai/vapor_animation_regression/run.py --report /tmp/vapor-animation-candidate.json
```

对精确修复前源码运行：

```bash
python tools/ai/vapor_animation_regression/run.py \
  --root /path/to/326c9886-checkout \
  --expect-baseline \
  --report /tmp/vapor-animation-baseline.json
```

需要 Python 标准库，以及包含编译器模块的 JDK。工具使用 `java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17` 编译临时目录；不需要单独的 `javac` 可执行文件，也不改游戏源码。

`--expect-baseline` 必须命中完整的 **41 个已命名失败**，多一个或少一个都会返回非零；它不把这些失败改写为通过。普通候选要求所有 73 项通过。

### 实际执行内容

- 从 `VaporClient.render` 提取实际 `now` 表达式、`VaporPuffs.draw` 的显示时刻参数，并提取 tick 内的 `VaporPuffs.prune` 参数。表达式在真实 Java 中执行，保留旧代码 `long + float` 先舍入、再赋给 `double` 的语义。
- 原样编译 `VaporPuffs.java` 和 `VaporTrail.java`。调用真实的 `add → draw → prune`；外部 `RenderSystem`、`BufferBuilder`、`ImmediateMeshGuard` 等只替换成记录输出的夹具。
- 每种采样率输入一秒，包含起点和终点：60 FPS 对应 61 个样本，144 FPS 对应 145 个样本。时钟覆盖 1,000、2²⁰、2²²、2²³、2²⁴、2²⁷、2³² tick；几何连续性覆盖其中 1,000、2²³、2²⁴、2²⁷。
- 粒子真实绘制同时检查普通纹理四边形与 shader-pack 三角扇；自由粒子与跟随飞机局部坐标的粒子。飞机变换由夹具提供平移与旋转矩阵，实际坐标应用由生产 `VaporPuffs` 执行。
- 检查出生前不可见、出生后渐入、寿命结束、保留当前插值窗口的清理时刻、翼尖轨迹寿命、暂停时重复输入一致。
- 同一显示时刻，删除另一个已过期粒子并交换数组位置，检查存活粒子的全部顶点/UV/颜色属性不变；检查清空后姿态序列复位、姿态初始化不消耗发射 RNG。

### 解释结果

`clock_*` 检查相对于任意精度时间参考的误差、停留帧和两个显示时钟的一 tick 偏移。年轻世界中的极小 `float` 误差也可能使旧代码不满足精确时间条件；这不意味着年轻世界已经肉眼可见地低帧。低帧反例由长时间世界中的真实粒子位置重复和跳变另外证明。

`puff_motion_*` 使用确定的速度、尺寸与寿命，统计实际顶点的局部运动重复次数、最大位移、相对时间参考的位置误差，以及 8 bit alpha 的最大帧间变化。alpha 本来就是整数，不要求它每帧都有不同的值。对于跟随飞机的粒子，重复次数根据去除飞机位姿后的局部运动计算，避免把飞机自身移动误当成粒子动画正常。

`swap_remove_survivor_pose_*` 的最大差值遍历全部顶点属性，包含坐标、UV、颜色。其数值不可直接解释为“移动了多少格”；候选要求差值严格为零。

报告记录实际生产源码的 SHA256 与 Git blob SHA，以及测试脚本 SHA256。基线必须是 `fix/farmesh-dh-ownership-cloud-20261202@326c9886df110071e23f0116ba58d47fc8674c26` 的凝结云源码；这一提交已经包含此前天空云与高速近景修正，但尚未包含凝结云修正。

## UV、尾迹中心与体积时间

```bash
python tools/ai/vapor_animation_regression/uv_probe.py --report /tmp/vapor-uv-candidate.json
python tools/ai/vapor_animation_regression/uv_probe.py \
  --root /path/to/326c9886-checkout \
  --expect-baseline \
  --report /tmp/vapor-uv-baseline.json
```

该工具原样编译 `VaporPreviewMesh`、`VaporTrail` 及四个 Wing 几何类，用身份矩阵下的顶点记录器执行真实 `sheet` 和 `trail`。体积模式则从 `VaporClient` 调用点及 `VaporVolume` 的 Seconds uniform 赋值提取表达式，在 Java 中执行，未运行完整体积渲染器。

7,722 个数值检查分为 22 组，包含逐顶点/逐帧检查，并非 7,722 个独立游戏场景。基线 3,699 通过、4,023 失败，严格匹配预先声明的 12 个失败组；候选要求零失败。具体检查包括整层纹理流动、同一尾迹端点的 UV 差、跨周期采样、head 显隐和新点 push 后旧点中心不变、连续年龄摆动及正常整数 tick 的旧相位保持。

重复纹理检查使用数学周期样本与实际输出 UV；它验证整层/整带整数偏移的等价性，不加载 GPU 纹理。体积模式保留原有 1,000 秒包裹，其噪声并未证明在该边界严格周期；此次只修先转 float 后取模的精度问题。

## 范围限制

这是 Java 逻辑和顶点输出回归。没有运行完整 Forge 构建、`reobfJar`、`sealCores`，没有验证真实 tick/render 事件注册、VS 的实际插值变换、GPU 纹理采样或 BSL；没有测量整合包 FPS。它也不模拟气动工作线程，不能据此认定每四 tick 的气动计算周期需要提高。

纹理 UV 与翼尖连续性由同目录的 `uv_probe.py` 独立验证；主回归不重复或替代该检查。
