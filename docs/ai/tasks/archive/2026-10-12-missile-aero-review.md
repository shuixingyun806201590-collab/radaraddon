# 导弹气动审查（2026-10-12）

- 状态：done（审查完成，缺陷未修；实体运行验收未运行）
- owner：GPT / aero-review-20261012
- 目标：评估现有游戏导弹气动的不足，提供可复现依据与优化次序。
- 范围：只读游戏源码；新增诊断工具、审查记录和可视报告，更新短交接。
- 基线：FlightKernelWork.java SHA256 `c0bf4935335836586d63886d6ec2921c06a9dd25d4723de7c62f19f9e978f095`；其他纯内核输入文件哈希由工具每次打印。
- 部署：未构建/替换模组 jar；未修改游戏 Java。源码测试不证明封存运行内核与当前源码一致。

## 必读入口
- `src/main/java/com/yourname/radaraddon/flight/FlightKernelWork.java`
- `src/main/java/com/yourname/radaraddon/flight/FlightPublisher.java`
- `src/main/java/com/yourname/radaraddon/MissileFlightProfiles.java`
- `src/main/java/com/yourname/radaraddon/munition/MissileBurnout.java`
- `src/main/java/com/yourname/radaraddon/MissileSteering.java`
- `docs/ai/BOUNDARIES.md`（封存公式、VS 坐标和弹丸限制）

## 已确认：源码与隔离计算
1. **横向加速度换算不一致**：Profiles:8 声明结构过载单位为格/s²，速度为格/tick。Kernel:248 将过载除以 20 后直接加到速度；按这套单位应除以 400。Kernel:345 的转角公式却包含两次秒/tick 换算。局部项差 20 倍，不代表所有实际转弯恰好强 20 倍。
2. **0.5° 分支不连续**：Kernel:203–205 直飞使用 1 子步，其余使用 4 子步。共同初始速度 (5,0,0)、弹轴 (1,0,0)、结构过载 200；目标偏航 0.49° → 输出偏航 2.805249°；0.51° → 0.492193°。目标偏差变小却产生更大修正，存在追踪抖动风险（实际画面未验）。
3. **转向积分产生额外能量**：初速 5，弹轴/目标偏航均 20°，关闭推力、基础阻力和诱导损失，一 tick 后速度 5.654828284。相同初速直飞仅因内置重力变为 5.000062500。逐步直接加垂直速度分量造成数值增能；诱导损失与限速可遮住问题，不能当作积分正确的证据。类中程弹滑行参数（coastDrag=.993、inducedK=.05、coastCap=5.25）同样得到 5.239871734；这是构造输入，不是实际发射记录。
4. **内核不按 gravity 标志排除自有重力**：两组相同直飞输入，仅 gravity=false/true，不论哪组都输出 vy=-.025；Kernel:265 无条件减重力。
5. **精确反向目标退化**：初始弹轴/速度朝 +X，目标朝 -X（构造非 AAM 输入，避免丢锁分支）；一 tick 后弹轴仍为 +X、偏航仍为 0°。Kernel:305 的归一化线性插值在反向矢量上没有确定转轴。这只证明该数学边界，不代表所有实战弹种都能进入它。

## 待运行确认：重力与阻力的实体边界
- Publisher:146 的 aero 判定看 profile.useGravity，而 :207 的 gravity 也看 burnout；:105 又把 gravity 写到实体 setNoGravity。
- Burnout.wantsGravity 对熄火 AAM 返回 true；多种导弹继承 AbstractArrow 并调用 super.tick。现有 MixinAbstractArrowMunitionLife 未见替换原版气阻/重力的逻辑。
- 因此存在“内核重力 + 实体重力”、额外原版箭矢阻力叠加的高风险；未实测每种实体/外部模组完整 tick 顺序，不能宣布所有导弹都重复计算。
- 下一步记录同一弹 tick 开头、原版 tick 后、制导回写后的速度及 noGravity，追踪唯一写入者，禁止凭猜测全局取消箭矢物理。

## 模型取舍与体验不足（不等同 bug）
- 基础气阻是按 tick 乘固定保留比例，缺少明确的速度平方气阻；高速/低速掉速曲线难自然区分。一般气动力参考：[NASA 阻力方程](https://www1.grc.nasa.gov/beginners-guide-to-aeronautics/drag-equation/)。可使用游戏单位的合并系数，无需模拟真实武器参数。
- 动压舵效有 10% 下限、最终过载最少 12；常见速度下迅速饱和。低能量状态仍保留较强控制，高速/低速手感层次不足。
- 所有气动弹迎角上限统一 20°；弹轴直接追随指令并硬限制迎角，缺少连续的响应时间/角速度状态。
- 空气密度只按世界绝对 y 线性下降，到 y=1029 后恒为 .58；是压缩地图的设计选择，高空差异有限。
- AI 过载乘 .32、末段过载增大、熄火后随时间衰减转向：玩法平衡和物理能力混合，建议分别表达以降低调参歧义。
- 推力按燃烧阶段固定加速度、硬最高/最低速：适合轻量游戏模型，但射程/转向损失容易被限速补偿掩盖。

## 建议实施次序（尚未执行）
1. 统一单位，明确重力/阻力/推力每 tick 的唯一计算和回写入口。
2. 修正积分能量误差、子步分支连续性与反向矢量边界；以本次探针为起点建立真正的回归断言。
3. 引入轻量、连续的速度—气阻和动压—转向能力曲线；保留游戏地图尺度，不急于完整六自由度。
4. 拆出弹体气动、发动机阶段、制导请求、AI 难度调制四层，再按弹种调参。
5. 固定场景验收：直飞加速、熄火滑行、恒定转弯、低速失能、不同高度、0.5° 两侧、反向目标；最后测试实际发射和近炸。

## 复核
- 命令：`python tools/ai/probe_flight_kernel.py --jdk "C:/Program Files/BellSoft/LibericaJDK-17"`
- 方法：直接编译现有 FlightKernelWork/FlightSample/FlightWrite 到临时目录，运行构造输入，退出后清理；不使用 Minecraft 依赖、不写生产 class。
- 所有数值单位均为游戏单位；没有将游戏速度直接解释为真实马赫数。
- 经验：暂不写入“修复经验”。当前事实/复现保存在本任务卡，修复并验证后再提炼到工作经验索引。
