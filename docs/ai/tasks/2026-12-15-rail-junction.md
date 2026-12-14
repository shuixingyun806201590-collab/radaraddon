# 2026-12-15 铁路交汇和关节渲染

Codex combat-client，integrate-track-20261213，构建 b04b2d194a5f，含 6261bdb0ad53。海猴 A4018385，原包 6C5E3D19 已备份。未改协议和蓝图。工作区无其余两个目标包和专服。

## 铁路

[根因和边界](../../../工作经验/lessons/rail-junction.md)。旧档 8 条已建线路离线回放，198 个位置与日志写入状态对应，195 处完全匹配，另 3 格仅云杉围栏方向不同。模拟补上后 50 条相关曲线端点方向相容。未改存档。测试用存档和回放导出不入库。

- tools/ai/rail_checks.py --no-mutations 全部 150 项通过。另选 country,link,link-turn,plain，40 项通过、7/7 故障注入检出。
- RailRepairCheck 通过交叉轴组合、围栏防误匹配以及本地回放。离线 reobfJar、sealCores、产物校验和替换后 SHA256 核对通过。
- 实机待验。战役施工开启时加载断点两端，检查 Campaign rail repair 日志，沿 0/5/34 号线共用段及 7/29 号线交汇双向行车，重进后检查轨道图、人工改动保护和未加载区块。专服和客户端尚未执行通车测试。覆盖前旧游戏进程已退出，日志未见保存完毕。

## 采样和机械臂

1797278279709 共 65536 个间隔，平均 56.1 FPS，1% low 7.4，P99 85.76 ms。单次 flip/poll 子集 1% low 8.99，342 次超过 100 ms。Spark 42Ghwlsjg3 只覆盖渲染线程，关节 CPU 绘制约 2.14%，远景地面网格和动态上传仍较重，不能推算服务器 TPS。旧日志 99 窗口实例数均为零。JOML 透视项改读 m23 并检查 m33，保留光影和缓冲区回退。HingeFacesCheck 通过，HingeInstancesCheck 在 AMD 610M、NVIDIA 5060 Laptop 两种关节最大顶点位置误差低于 4.6e-7，Java 21 测试有 LWJGL JNI 版本警告。待验证实机无光影主视角 [Hinge] instance shader ready、hingeInstances 以及同场景慢帧，不能据此认定端到端提速。
