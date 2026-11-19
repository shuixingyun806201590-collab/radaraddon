# CREW-P3T 联合卡：TURRET 会话对 A 段的核对意见（11-18）

对象：`card/crew-p3t-turret@db3dc37d4` 的 `docs/ai/tasks/2026-11-18-crew-p3t-turret.md` §3.1、§4 A1–A4。结论：签名都能照做，`groundPort` 能做；下列各条请改进卡面（都是 A 段的措辞 / 边界，不涉及 B 段）。本文件只是意见的落盘副本（跨会话消息两次没发出去），不是任务卡；联合卡改完后可删。

## nearest（Q-T2）
0. `static @Nullable TurretRingBlockEntity nearest(ServerLevel level, Object ship, BlockPos seatYard)` 可以照做：范围 = 这条船上装着炮的激活座圈，比座位格到座圈格的船坞距离（格中心欧氏距离平方），相等取船坞坐标最小。请写进卡：① 距离按搭建位置算，不随炮塔转角变；② 结果随"哪座炮塔激活 / 装着炮"变化——炮手正在用的那座被收起或炮被拆时，下一刻可能换成另一座。一次持有期间要不要锁定同一座由后端（3.2）定，A 段只给无状态查询。`all()` 保留。炮镜不需要 hold / release，同意。

## groundPort
1. 返回新顶层类 `turret/TurretGroundPort implements GroundTurretPort`（不写匿名类）。它引用 `ai/ground/gun` 的 `GroundTurretPort`、`GroundGunLoader`、`GroundGunFrame`，只读引用、不修改；请在"不许碰"里写明。
2. 只对 CBC 大炮（`MountedBigCannonContraption`）有效；机关炮返回 null，后端对机关炮直接用耳轴的 `fire(who) / ceaseFire(who) / shots()`。写进 3.1 和 3.2 的选路。
3. `bore / insert` 走 `GroundGunLoader`，它只认闭合的速射炮闩（`QuickfiringBreechBlockEntity`）：别的炮闩 `bore()` 是 `BORE_UNKNOWN`、`insert` 为 false。"车组装填"只对速射炮闩的炮成立，螺式 / 滑楔炮闩和铸铁炮尾的炮仍是"打掉已装的那发"。写进 §1 和 Q-T1。
4. `command(yawLocal, pitchLocal, slew, urgent)`：接口注释说俯仰"立即跟随、调用方限速"。耳轴有自己的伺服，按最大速率（60°/s）下达，不是瞬移；方位按传入的 slew。`urgent` 无区别。`gunYawLocal / gunPitchLocal` 读伺服当前值，不是目标值。
5. 角度约定：`gunYawLocal` 按 `GroundGunFrame` 的船本地 MC 偏航，= 耳轴搭建朝向的偏航 + 座圈转角；换算放进不含 MC 类型的纯数学类 `turret/TurretBearing`，A1 的 `bearing` 才能离线测。
6. `shipRotation / shipOmega / shipWorld / pointVelocity` 全经 `VsPhysics` 取，写法照 `GroundTurretMount`；不在船上的座圈 `groundPort` 返回 null。

## 措辞更正
7. `shots()`："逐刻累计炮闩、弹匣、缓冲的减少量"只适用于机关炮。大炮是在 `fire` 那一次调用里，按炮口附近新出现的 CBC 弹实体判定并计数。分两句写。

## 验收
8. A1、A2 没问题。
9. A3 写成"先做可行性探查，带降级路径"：容器里只装过铸铁炮（炮尾块）和机关炮，没装过速射炮闩的钢制炮，`GroundGunLoader` 也没在耳轴的 POCE 上跑过。先在容器里搭"速射炮闩 + 药室 + 炮管"上耳轴、调真的 `GroundGunLoader`。成立按 A3 交；不成立（CBC 拒绝组装，或装填对耳轴上的构件不生效）把原因和日志写进第 6 段，`bore / insert` 降级为 `BORE_UNKNOWN / false`，装填走 Q-T1 另开卡。
10. A4：`fire(who)` 一次只按住 10 刻；措辞写"每刻调用 `fire(CREW)` 共 40 刻"。

## 基线
11. 卡头基线 integrate@1ca425ec7 含 P2b `09904ea42`：请确认也含耳轴发黑的修复（`feat/turret-loader@13601199`，改的是美术生成器和两个模型）；不含则 A 段从含它的整合线开。

## 另：质量（Q-T3）
已开 TURRET-P5 卡（`2026-11-18-turret-p5-ballast.md`）：补的是重力，不是惯性质量；TAOV 池船"质量低于 75% 两秒判死"读的是惯性质量，P5 救不了，AI 坦克用座圈前仍要另做满血质量重设。
