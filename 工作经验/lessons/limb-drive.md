# 机械肢控制与 VS 抓取

[VS 抓取、触手直控、悬吊与光矛](limb-claw.md)涵盖双端施力、准星反馈、末段捕获、姿态限位与松键排查。

LimbCoreWalker 原来只记录丢腿，修复未重置。修复脚应从 READY 走接地确认，地面高度要扣 footR。退出时先保留 walker 引用，清理物理目标，避免移除后再查不到。复测见 [任务卡](../../docs/ai/tasks/2026-12-14-limb-drive.md)。

## 驾驶座和坡面 f401fe4e3

驾驶座用 CrewSeatEntity.seatCell 和驾驶员角色，服务器复核 AI 驾驶权。机械腿优先，只有臂的车辆保留原驾驶。待实机检查多人换座、头盔切换、轮盘和坡面抬脚。
原触地取当前 XZ 配预测列高度，跨阶后可能落错层。改为接地复查、失足重试、坡向倾斜与垂速补偿。单改倾角仍会在 5 m/s 陡坡卡住，已越界的后脚也不能持续压低机体。python tools/ai/limb/check_slopes.py 完整 10 组通过。四足 speed=6 secs=12 的 hill/steep 速度统计由 1.083/1.620 到 5.266/4.941，仍有非零地面重叠。整合包实机待验。

## 2026-12-14 步行机 P1–P6

同一底座重装时还要按关节、脚格和朝向刷新规划器。沟壑只给机体高度插值，脚必须复核接触。CORE_TRACE 和 CORE_LEGS 同看支撑数、锚点和 reach 比例，避免把墙沿的行程耗尽当作动力不足。

## 2026-12-15 触手与步态
触手仅检自身和地形会遗漏异船，需按实时坐标变换补查，并扫关节过渡。ClawRoute 先无损搜索再付费，单次高墙代价会在封墙用完预算。爬行直接提升 SPEED 后 20/22，保留换手时序、稳定低机体才加速后 22/22。CoreSim 在 6 格/秒坡面全局改选点后重叠 0.2203，限制评分到转向或高速并缩小反滑干预后十组通过。[记录](../../docs/ai/tasks/2026-12-15-claw-route.md)。

## 2026-12-15 侧坡和伸缩
横坡漂移回归用 python tools/ai/limb/check_banks.py，观察 yawDrift 和 volGround（R 行索引 4 和 8）。对角双支撑沿接触连线无法完整提供姿态力矩，侧坡按承载限制残余力矩，支撑脚复核地面升降。伸缩量只改运行时下游枢轴和末端，保留装配锚点，避免拆卸错位。见 docs/ai/tasks/2026-12-15-limb-slide.md。

## 2026-12-15 高速停步和跨关节伸缩
支撑复核应和 CoreHull.reach + REACH_SLACK 一致。规划减速过早停止换步会在机身惯性滑动时丢光所有支点，用 check_brakes.py 复测，检查真实速度和目标是否分离。滑臂扫描不可命中第一组就返回，FK 用上游累计偏移，每组套筒用相邻偏移差。实机看 [limb-slip]，见 docs/ai/tasks/2026-12-15-limb-brake.md。

## 2026-12-15 全向步行
座位轴保持机身航向参考，运动向量驱动步频、预测和候选落脚。切换横移不要重算 setDirection。制动按真实纵横速度继续换步。按每组行程同步，套筒用本段，关节用上游累加。运行 tools/ai/limb/check_motion.py 检查实际位移和转角，见 docs/ai/tasks/2026-12-15-omni-walker.md。

## 2026-12-15 街区跨障
- [验证与待测](../../docs/ai/tasks/2026-12-15-walker-urban.md)。CoreGround.cast 按格，WheelLevelProbe 按碰撞形状。上表面命中只在同格高度范围内用真实 top 校正，洞顶不得吸脚。用整格体积检查半砖会虚报重叠。姿态过滤孤立高点不能抹去脚底碰撞和摆腿净空。

## 2026-12-15 跑跳与自动攻击
- [任务](../../docs/ai/tasks/2026-12-15-bound.md)。跑动时短暂支撑窗口与地面推力不足会叠加。CoreSim 必须与 VsFootInducer 一起计入 launchForce，用单 tick 输入测 rise。SiegeSoldier 不实现 Enemy，按具体阵营子类识别。

## 机械肢存档与 VMod 复制

先用 tools/ai/limb/check_limb_schematic.py 核对 LimbParts 与 entityData。复制后以锚点和相对偏移校验归属，避免按旧 UUID 接管原机。见[缺段样本与回归](../../docs/ai/tasks/2026-12-15-limb-save.md)。
