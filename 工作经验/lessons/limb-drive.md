# 机械肢控制与 VS 抓取

海猴 VS 2.3.0-beta.10 的 core.impl.shadow.Aq 字节码 385、409 依次调用 applyForces 和 applyForcesAndLookupPhysShips。足底力走前者，抓取锚只在后者取双方即时变换和点速度并施力，禁止两个入口重复施力。对方不存在时跳过，避免缓存位置继续拉动。双端限幅按约化质量。

LimbCoreWalker 原来只记录丢腿，修复未重置。修复脚应从 READY 走接地确认，地面高度要扣 footR。退出时先保留 walker 引用，清理物理目标，避免移除后再查不到。复测见 [任务卡](../../docs/ai/tasks/2026-12-14-limb-drive.md)。

## 驾驶座和坡面 f401fe4e3

驾驶座用 CrewSeatEntity.seatCell 和驾驶员角色，服务器复核 AI 驾驶权。机械腿优先，只有臂的车辆保留原驾驶。待实机检查多人换座、头盔切换、轮盘和坡面抬脚。
原触地取当前 XZ 配预测列高度，跨阶后可能落错层。改为接地复查、失足重试、坡向倾斜与垂速补偿。单改倾角仍会在 5 m/s 陡坡卡住，已越界的后脚也不能持续压低机体。python tools/ai/limb/check_slopes.py 完整 10 组通过。四足 speed=6 secs=12 的 hill/steep 速度统计由 1.083/1.620 到 5.266/4.941，仍有非零地面重叠。整合包实机待验。

## 2026-12-14 步行机 P1–P6

同一底座重装时还要按关节、脚格和朝向刷新规划器。沟壑只给机体高度插值，脚必须复核接触。CORE_TRACE 和 CORE_LEGS 同看支撑数、锚点和 reach 比例，避免把墙沿的行程耗尽当作动力不足。
