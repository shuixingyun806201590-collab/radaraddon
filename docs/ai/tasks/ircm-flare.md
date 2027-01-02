# 吊舱自动抛洒
- 执行与构建负责人 Codex，工作树 D:/CodexBuilds/ircm0102，基线 feat/heli-ircm-int@2409edc9。沿用[原效果卡](2026-11-05-heli-ircm-effect.md)分支交付边界。
- 范围为 heliircm 服务、事件、IrSeekerFlight、CloseMissileCommand、MunitionRuntime 终止回收和对应测试。复用三款吊舱的 300 格判定、真实 IR TRACK 及已有干扰云。
- 核验接近、右侧投放、双舱去重、同船节流、飞越锁止、失效回收、两条制导路径。仅做离线验证，不跑 TK-017。

## 实现与验证
- 功能提交 feat/heli-ircm-int@606ec165c。原五参 offsetAim 只偏移，新重载传入世界速度（格/刻）。普通弹取 worldDelta，托管弹在 consumeIrcm 用逻辑速度乘 0.05。每次只取首个命中舱，翼尖向外、球头向下，局部下后偏置，叠加船速与 1.2 格/刻抛速。
- 单弹 6 刻、同船 4 刻。世界坐标相对运动满足两样本、径向远离、距离平方超过最小值加 64 后锁止。在 300 格内跨角度盲区时保留已有心跳。普通移除、托管终止释放，托管表现切换保留，10 刻无心跳回收。拆舱或船失效后不会由计时器续发。
- test_heli_ircm_effect.py 通过。数学 2574、制导 208、运行时 56、世界 195（含新增 88 项，使用实际 DecoyCloudIndex 和 DecoySim），55/55 行为变异被捕获。test_munition_runtime.py 通过 76 项。Git LF 导出下 test_heli_ircm.py 42/42 变异和 workspace.py check 均通过，Windows CRLF 检出会令旧文档超字节限额。
- git diff --check 通过。与 origin/integrate-cannon-1230@51296df4b11f 做 merge-tree 无文本冲突，未执行合并。当前历史缺共享清单 364 项，禁止以该旧基线覆盖海猴。游戏运行待验。

## 交付
- 606ec165ce45 已推送、登记共享清单并通知海猴组包会话。仅待合入整合分支，未替换客户端或专服。无协议、数据迁移或入库要求。
- 离线 reobfJar 与 sealCores 通过。首包构建标识无效，定位到 Gradle 子进程缺失空值 Git 配置项，离线构建进程内隔离配置后重建。最终 early-warning-0.1.5.4.jar 的 build 为 a2f8b3eaefae，dirty=false，SHA256 为 b80a3f347a9c06d3421647d21c2a903ecf79719c2aa34b6ac9ee2c11cd08fdf1。CRC、三份封存与对应明文移除、两条调用链的类引用均通过。此包仅验证指定基线。
