# Grok：空空/地空机动能力与机载红外发射链修复

- Owner：Grok 实施，GPT 代码验收。用户反馈：空空、地空及其所称“炸弹”机动不足、难以命中飞机；机载雷达锁定后红外弹无制导。
- **返修（2026-10-14）：本地 046db71 不放行，见 [返修卡](2026-10-14-missile-authority-ir-rework.md)。用户定：红外须真实捕获，F0–F5 全做完再验收。**
- 状态：返修已提交到分支 `grok/missile-authority-ir`，证据见 [V01–V18](../../evidence/2026-10-14-missile-authority-ir/v01-v18.md)。未部署，未游戏复现。基线 `d81e445895b3512069f0f9771ba60b0612e14a8f`。口头炸弹型号仍待用户补充。
- 本卡先修现有武器，不能等学习脑或工坊 V2 实现。此前“学习脑中保留V1”的边界不妨碍此卡修复用户现在明确报告的旧武器问题。
- 必看 [证据、逐文件方案和验收](../../designs/missile-authority-ir/2026-10-14-review.md)。关联 [AGM总卡](2026-10-13-agm-complete-grok.md)、[气动返修记录](2026-10-13-missile-aero-gpt-review.md)。旧气动卡的静态通过不证明当前机动/红外链路可用。

## 直接给 Grok 的提示词

先读根 AGENTS、最新交接、本卡与细则，核对实际 HEAD/当前运行包来源；不要用昨天的参数或旧探针成功摘要代替现状。保留其他破坏/光电/气动任务改动。用户此会话指定你写代码、GPT验收；本轮沿用代码范围，不默认部署或要求游戏实测作为代码放行条件。

将问题拆为三条：AAM/SAM有目标但实际横向加速度不足；红外从机载雷达提示到自身捕获/精确发射绑定/Runtime制导可能断链；炸弹按普通航弹、滑翔/制导弹及真实运动owner分类。禁止先把全部弹种统一乘过载、恢复错误单位或扩大近炸掩盖问题。

### 已确认的源码事实

1. `MunitionTypes` 的近距红外 kind3 用 `MunitionProfile.prototypeCloseMissile` 和 `FlightKernelWork.step`；`FlightPublisher.steer` 对它只转交 `CloseMissileCommand.offer`。旧 `MissileFlightProfiles` 的220/262不直接控制其真实舵面力学。
2. `prototypeCloseMissile` 的气动系数复用 `prototypeRocket`（源码注释明确），主升力系数0.15、参考面积0.02、初始总质量12；只增加姿态舵面不等于已有足够横向力。细则有主升力项数量级核算，不是实测总过载。
3. 旧路径 `MissileDynamics.availableG`、`FlightKernelWork.availableG` 及 `SeekerGLimit` 各有AI系数0.32；不证明同一路径连乘三次，也不证明kind3实际力学直接乘它。逐consumer清点，不能用降低正常追踪能力代替过靶状态。
4. `AirborneRackFirePacket` 对13/16要求 `seekerShipId`，会覆盖雷达targetId；单有雷达锁不代表红外捕获。其 `pendingShip` 条件通过 `isRadarSeekerKind` 包含13/16，已有锁时会绑定；不能误报“所有红外都没有register”。
5. `FcrWeaponActionPacket.tagNearby` 对非零目标已调用register，包括IR；但通过附近/全世界搜弹回退，无法证明绑定一定是本次发射。MGS部分“禁止火控强锁”注释已不能代表所有实际入口。
6. MGS对IR强制PURSUIT；新Runtime命令还需经历 `register→TRACK_DATA→seeker→offer→observe→command.guidance→kernel`。存在目标NBT不等于这些阶段全部有效。

## 分阶段实施

| 阶段 | 必做内容 | 交付证据 |
|---|---|---|
| F0 | 每种报告弹药登记entityId/kind/profile/version、玩家/AI/挂架入口、实际物理owner；加入有界定向trace | 能区分无目标、未捕获、未注册、命令过期、舵面/力学饱和、失锁/过靶、冷投哑弹 |
| F1 | 修红外的服务端雷达cue→捕获；真实spawn引用/shotId事务绑定；旧实体及kind3接管/重载/虚实转换保持同一身份 | 正例必有实际舵令和轨迹响应；无锁/不可捕获不能伪造锁；多玩家并发不串弹 |
| F2 | 给kind3建立独立版本化制导弹气动/控制参数；量化横向响应，检查力矩/稳定翼/升阻/单位与命令时间 | 直接调用生产kernel的响应曲线，不能只测鼻向变化或增大旧structG |
| F3 | 修旧AAM/SAM的实际转向瓶颈；区分身体转动与航迹响应；清理未经论证AI物理削弱；复核PURSUIT/拦截指令质量 | 玩家/AI同弹物理按显式profile；冷投/正常首攻/过靶三类分开；保留正确单位及无增能 |
| F4 | 按实际支持修制导航弹/滑翔弹；普通无舵航弹不添加自动追飞机 | 每型号写明适用/不适用/待用户确认；不以同名统一套空空参数 |
| F5 | 完成细则V01–V18、旧数据/协议/封存构建，交GPT实际diff | PASS/FAIL/BLOCKED/NOT_RUN逐项；代码与游戏效果分开 |

F1/F2均是本轮优先项，必须既证明目标链路接通，也证明真实运动能响应。不要只把HUD改成“已锁定”，不要让模型或雷达每tick强写目标掩盖失锁。

## 验收红线

- `/400` 等格/tick与秒的正确换算保留；不能恢复旧20倍加速度错误、最低速补能或双物理推进。
- 过靶抑制仅用于真正错过后的阶段；首次合理拦截/垂发转入/冷投点火不能被提前永久取消。不得通过普遍降低G让“过靶后很少追回”测试好看。
- 不改弹头、扩大近炸/目标判定、无条件穿透干扰来凑命中。IR不是雷达持续制导，但允许经合法雷达提示后由红外寻的捕获。
- 新profile版本和旧存档迁移有明确方案，不同版本不能悄悄用同一ID/版本表示不同力学。
- 提供base/head、文件方法、生产入口测试、完整命令/日志。跑Java17生产代码及必要Forge编译；依赖缺失报BLOCKED。GPT亲自运行项和Grok提供证据项分开。

本次GPT仅查源码并做升力项算术核对；当前工作环境无javac，未运行Java探针/编译/游戏。不能把本卡写成已经修好。
