# CREW-P3T A 段（`turret/TurretGunPort`）结果

- 卡：`card/crew-p3t-turret@1089453cd` 的 `docs/ai/tasks/2026-11-18-crew-p3t-turret.md`（§3.1、§4 A1–A4）。那张卡不在本分支上，这里只记 A 段的第 6 段内容，合线时由 CREW 并回卡里。
- 执行：TURRET 会话；审查：Opus 审卡会话（卡头 ROSTER 例外）
- 基线：`integrate-20261014@a03253a59`｜分支：`feat/turret-p3-port`
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)

## 做了
- 新增（都是顶层类）：`turret/TurretGunPort`（`nearest / all / gun / bearing / sightLocal / hold / ammoUnits / ammoStacks / takeAmmo / groundPort`）、`turret/TurretGroundPort implements GroundTurretPort`（另有 `insertItem(stack, simulate)`）、`turret/TurretBearing`（纯数学）、`turret/TurretLeaseRules`（纯逻辑）。
- 耳轴 `TurretTrunnionBlockEntity`：`command(int who, …)`、`halt(int who)`、`fire(int who)`、`ceaseFire(int who)`、`shots()`、`lease()`；内部写入 `lay(…)`（包内，不进租约）。炮塔上的耳轴用座圈的租约，单独的耳轴用自己的。
- 审卡各条：
  - H1 `hold(ring, who, now)` 只续租；
  - H2 只有不带 who 的旧方法（`/radar_turret` 用）按 HAND；座圈收起时放平炮改走 `lay`，并先松扳机；who 版 `command / fire` 在座圈未激活或收起中拒绝；`halt(who) / ceaseFire(who)` 收起中照常放租约、松扳机；`nearest / all` 只返回激活且不在收起的座圈；
  - L3 机关炮持扳机者丢了租约（更高写者接手、收起）→ 下一刻松扳机；
  - M2 `gunYawLocal / gunPitchLocal` 从 CBC 炮实体量炮膛方向；
  - L2 炮镜挂件：`TurretLiveInteraction` 原来只把点击交给原方块的 `use`，手里物品的 `useOn` 走不到；已补成原版顺序（方块没接就交给手持物品的 `useOn`）。
- 对 `ai/ground/gun/*` 只引用（`GroundTurretPort`、`GroundGunLoader`、`GroundGunFrame`），没改。`crew/*` 没碰。无新存档键、无网络包、无注册 ID。

## 与卡面不同 / 卡上没写而我定的
- `groundPort` 对**机关炮返回 null**，不在船上的座圈也返回 null（卡上没写）。后端对机关炮直接用耳轴的 `fire(who) / ceaseFire(who) / shots()`。
- `shots()`：卡上写"逐刻累计炮闩、弹匣、缓冲的减少量"，那只是机关炮；大炮是在 `fire(who)` 那次调用里按炮附近新出现的 CBC 弹实体计数。计数不存档（方块实体重载后从 0 起）。
- 机关炮 `fire(who)` 返回 true = 扳机被接受且弹匣非空，不是"这一刻出膛了"；出膛看 `shots()` 的增量。
- `groundPort.command` 的俯仰按耳轴伺服最大速率 60°/s 走，不是瞬移；`urgent` 无区别。
- 装填只对**闭合的速射炮闩**成立（`GroundGunLoader` 的限制）：螺式 / 滑楔炮闩、铸铁炮尾的炮 `bore()` 是 UNKNOWN、`insert` 为 false。
- `nearest` 是无状态查询：炮手正在用的那座被收起或炮被拆，下一刻可能换成另一座；一次持有期间要不要锁定由后端定。
- A4 的"每刻调用 40 刻"在容器里是测试驱动器连续 40 次调用（每客户端刻一次、在服务端线程执行），不是严格的 40 个服务端刻。

## 验证
- **离线**（`tools/ai/turret/test_turret_pure.sh --mutate`）：69 过；变异 29 / 29，其中本段新增 7 个（收起中放行、丢租约不松扳机、持有者自己不能停、搭建朝向加反、船姿态用反、偏航方向反、仰角漏掉横向分量）。覆盖 A1 全部五条。
- **容器真客户端**（运行已验·容器，第 33 轮，[日志](evidence/crew-p3t-a/turret-test-run33-log.txt)）：`TURRET_TEST done: 156 pass, 0 fail`。
  - A2：原有全部场景（含 `/radar_turret` 走的 HAND 路径）通过。
  - A3（船上炮塔换成 CBC **钢制速射炮闩 + 药室 + 两节炮管**，`MountedBigCannonContraption`，经 `nearest → gun → groundPort`）：
    - (a) 弹丸进膛同一刻 `bore()` EMPTY → SHOT；药筒 2.1 秒后被接受，同一刻 READY；
    - (b) 弹丸进膛的同一刻再塞药筒：`insertItem(simulate)` 返回原栈、真装也被拒（CBC 冷却）；
    - (c) 一叠 3 发弹丸只进 1 发，返回 2；
    - (d) `fire()` 为真，同一刻 `shots()` +1、空中 1 发 CBC 弹、膛不再 READY；空膛再 `fire()` 为假且不计数；AI 的 `fire` 被拒。
    - 结论：**车组装填对耳轴上的速射炮闩大炮可行**（卡 Q-T1）。
  - A4：车组按住扳机 40 次调用，单独耳轴和炮塔里的耳轴 `shots()` 增量都等于弹匣实际减少（3 / 3）。
  - 另验：车组持扳机时 AI 不能俯仰、开火、转座圈；手接管后 5 刻内松扳机并拒绝车组（L3）；收起中车组的 `command / fire` 被拒、`halt / ceaseFire` 被接受（H2）；经端口下令后读回的炮膛方向与命令相差 < 0.5°，只靠 `hold` 3 秒后租约仍归车组（M2、H1）；倾斜船上 `bearing` 把炮膛延长线上的点换回座圈转角和仰角（差 < 0.5°）；`sightLocal`。
- 第 31、32 轮各有 2 项失败，原因都在测试本身：31、32 轮是我等 3 秒没续租导致租约过期（补 `hold` 后通过）；32 轮另有一项旧的真按键换色没点上（按键早于客户端拿到染料），第 33 轮通过，测试里加了"没点上重按一次并记日志"。
- **没验**：整模组 gradle 编译（容器只编炮塔相关真源码 + `ai/ground/gun` 三个文件）；真 `VsPhysics` / `VS2ReflectionHelper`（容器是替身）下的 `shipOmega / pointVelocity`；`GroundGunnery` 真的驱动这个端口（B 段的事）；炮镜物品点激活炮塔上的耳轴（物品不在本分支，只按原版顺序补了转发）；`takeAmmo` 取出真弹药（只验了不匹配时不取）；非速射炮闩的大炮；存档重进后的 `shots()`。
