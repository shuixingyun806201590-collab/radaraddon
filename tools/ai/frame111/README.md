# FramePulse 清晰外推的离线参考

仅用 Python 标准库验证算法和线程交接。工具只接收合成像素数组，不加载游戏或 DLL，没有呈现、改配置或写入游戏目录的入口。候选画面数不代表显示帧数。

从仓库根目录运行以下轻测。

    python -B tools/ai/frame111/test_pulse_reference.py

## 数据和时序

- 一个生产者调用 Pulse.publish，完成后可立即复用输入缓冲。Snapshot 独立持有当前真实帧的颜色、带 HUD 的完整原图、精确 HUD 覆盖掩码、正向深度和物体残余运动。只保留最后一张真实帧及消费线程正在处理的旧引用。算例最多 512² 像素，面向小图验证。
- 相机和矩阵使用同一个世界原点、行主序、列向量。新裁剪坐标由最新 world_to_clip 乘原 clip_to_world 得出。原点位于图像左上，深度 0 近 1 远，NDC 的 Z 在 −1 至 1 之间。velocity 用向右向下为正的像素/毫秒，不含已由矩阵表示的相机运动。
- 唯一消费线程在可能呈现的时刻调用 poll，时间使用同一单调时钟的纳秒数。取锁失败或未到截止时间即返回，不等 B。默认 20 ms 截止，允许 18 至 22 ms，候选间隔默认 10 ms，连续上限默认 2 张，可设 1 至 3。错过周期不补发。计算期间如果 B 已发布或发生 cut，旧结果作废。换世界、切换镜头及分辨率变化前调用 cut 并使用新 epoch。
- 单次前向投影取最近像素，冲突保留投影深度较近者，洞、异常向量和深度断层沿用原像素。HUD 掩码覆盖处总取完整原图，绝不将原图 HUD 当世界颜色移动。连续外推始终基于 A。无新姿态、姿态旧于 8 ms、相机视口位移超过 16%、遮挡拒绝超过可见区域 12.5% 或 A 旧于 80 ms 时整张保留 A。后三个空间或时效阈值属于参考参数，尚无硬件标定。
- Counters 记录尝试、计算通过的候选、上限回退、防糊回退、被新帧取代和平均 CPU 计算耗时。模拟输入以确定性结果验收，运行时间因机器而异。开关对比的 1% low 必须由实际成功呈现的时间戳计算。

## 接入限制

当前 SR 0.9.3-alpha.2 的 PresentWorker 等待已提交的批次，公开接口没有空队列超时提交能力。FramePulse.present 只有成功呈现后的计数。NativeInputs 的相机来自 AFTER_LEVEL，运动由相机和深度推导，不能当作独立物体残余速度再次叠加。NGX 的纹理与帧槽、信号量及退休流程绑定，不能由独立线程重复提交。

上线还需要唯一呈现线程提供的截止回调、独立持有且同步完成的真实帧资源、晚到姿态、准确 HUD 覆盖和相应的呈现 ID 与资源回收机制。当前附件不会激活该工具。视觉和 1% low 硬件验收仍待具备这些条件后进行。


## 诊断附件

沿用 frame76/continuity 的编译入口。诊断项在自有采集入口、生成分派返回和成功呈现三层取值，未修改 SR 或 X2 判定。默认不向正式游戏安装测试附件。

- [Frame111] 独立于 [Frame93] 每五秒按 AFTER_LEVEL 回调汇总，期间重置历史也不丢数。没有世界绘制回调时不会出这条记录。attempts 包括非主相机和重复回调，不能直接当作帧率。
- GUI、SHADER_ACTIVE、SHADER_LOADING、UPSCALE、NO_MANAGER、FG_OFF、WATCHDOG 和策略类计数表示首次拒绝位置。HISTORY、MOTION_SKIP、SOFT_SKIP、REQUEST 为已采集的 NGX 样本用途。请求生成不等于已显示生成帧。
- FG_ERROR、FG_UNEXPECTED_COUNT、FG_RESET、FG_OBSOLETE、FG_LATE、FG_HIDDEN、FG_FORWARDED 为异步生成线程的结果，和相机计数可能相差一个或多个窗口。FG_FORWARDED 是交给 SR 的中间帧，只有 generated 才是呈现成功计数。present 含 generated。
- 运行 python -B tools/ai/frame111/analyze_windows.py 第一份-frames.csv 第二份-frames.csv 输出截止窗口对照。它只按原始时距估计时间条件，不把候选时点加入 FPS。对照采样须同步记录世界、UI、镜头路径、分辨率、开关及实际包版本。

## 独立 GPU 测试

warp.comp 使用测试独占的输入和输出，由同一上下文依次执行六次计算。先清空并检查姿态，再按深度、源序号两轮竞争，随后屏蔽危险像素、汇总覆盖率、写出原像素。每个 8×8 工作组先在组内统计拒绝和可见数，最后每组至多两次全局相加。世界颜色只取一个原始像素，文字和半透明 HUD 掩码像素直接取原最终图。合成输入、CPU 参考和离屏输出均不作为游戏实拍。

用 Java 17、LWJGL 3.3.1 的 core、opengl、glfw 和对应平台 natives 设好 LWJGL_CP。以下在仓库根目录运行，目录指向独立测试输出。

    javac --release 17 -proc:none -encoding UTF-8 -cp "$LWJGL_CP" -d "$OUT" tools/ai/frame111/WarpProbe.java
    java -cp "$OUT;$LWJGL_CP" WarpProbe tools/ai/frame111/warp.comp "$OUT/synthetic"

示例为 Windows PowerShell。图像只用于确认硬边、文字和准星的像素位置。测试用了同步读回断言，不从这里计算呈现耗时或低帧改善。
