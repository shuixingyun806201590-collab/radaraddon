# 机械肢控制与 VS 抓取

海猴 VS 2.3.0-beta.10 的 core.impl.shadow.Aq 字节码 385、409 依次调用 applyForces 和 applyForcesAndLookupPhysShips。足底力走前者，抓取锚只在后者取双方即时变换和点速度并施力，禁止两个入口重复施力。对方不存在时跳过，避免缓存位置继续拉动。双端限幅按约化质量。

LimbCoreWalker 原来只记录丢腿，修复未重置。修复脚应从 READY 走接地确认，地面高度要扣 footR。退出时先保留 walker 引用，清理物理目标，避免移除后再查不到。复测见 [任务卡](../../docs/ai/tasks/2026-12-14-limb-drive.md)。
