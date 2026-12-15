# 上传分流与近景优先

Codex combat-client。海猴原包 76f35cd3d16a，发行 d3aefb9448fd，SHA256 前缀 594911EE。备份和发行包位于 C:/Users/3k9s/.codex/releases/d3aefb9448fd。原进程 34524 正常退出，日志确认各维度已保存。未修改启动器、存档、VS 或 DH 导入代码。

## 边界

- 另一个工作树 radar-motion 的 DH 导入三期在本次封装时尚未提交，异常归属见[地景任务](2026-12-15-dh-column.md)。本轮仅改客户端通用上传和已有单机后台生成调度。
- 小于 32 KiB 的合格批次独立轮转，额外映射 0.5、1 或 2 MiB。FrameCost 的 isolatedSmall 为大区至少三页标慢时小区成功次数。pageProbes 是提前试写次数，pageRecoveries 为其中恢复次数。保留现有按设备择优逻辑和 radaraddon.disableQuadStream 诊断开关。
- 单机前台每约 250 ms 检查当前客户端世界实际区块到达。至少 32 块每秒、至少两次 33 ms 慢帧且慢帧占比至少四分之一，短期限远景额外并发，始终允许第一组运行。arrivalBursts 用于核对触发。暂停和长间隔清空窗口。沿用 radaraddon.disableDhGenerationPacing。

## 独立验证

- tools/ai/StreamRecoveryCheck.java、QuadStreamCheck.java、UploadTunerCheck.java，LWJGL 3.3.1，AMD 610M 和 RTX 5060 Laptop 各 960 次隔离读回及 72 组光栅检查通过。Java 21 有 LWJGL JNI 警告。
- 用 76f35cd3d 与发行源码的 QuadStream 强制四大页暂停，按 QuadStreamCheck 的 run 每组 128 次，预热 10 组、采样 51 组。96 顶点中位每次独显 3640→1851 ns，核显 7820→5300 ns。512 顶点独显中位 6326→6203 ns 但 P95 10510→19236 ns，核显中位 12840→7767 ns。无光栅微测，未启用游戏自动择优，不能推算实机帧率。
- GenerationPressureTest 22 项通过。arrivals 模式回放 1797340750307，4496 帧中 111 次触发，846 帧限一组。回放无真实 GC 和 C2ME 队列输入。离线 reobfJar 含 sealCores 通过，核验 ZIP、提交、封装资源和安装哈希。
- 待实测混合光影、菜单、转向时近景到达、尾帧和远景追赶时间。未以本次结果判定此前单次 VS 服务器长 tick 的根因。

## 合线补记

部署后收到共享队列规则并登记 d3aefb9448fd。已装包保留原装 76f35cd3d16a，缺 integrate-vs-idle-20261215 的 71442bac94f6 和 integrate-sead-dead-20261210 的 2b8e11dc8bcb。两线的后续组包由相应负责人协调。git branch --contains 已确认 DH 线 71442bac9 和城市线 e9a876e32 均已合本轮上传功能，未另行唤起会话或二次覆盖。对已装包和候选包重新运行共享清单检查后再发布下一版。
