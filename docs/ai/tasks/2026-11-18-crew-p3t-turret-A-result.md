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

## 审查结论（A 段代码审查，11-18，Opus 5.5 审卡会话；`feat/turret-p3-port@7216f6a48`，按卡头 ROSTER 例外由 Opus 审）
- 交付物：基线 `a03253a59` 在整合线上；`git merge-tree` 对当前整合线无冲突；只改了 `turret/*` 和测试台，`ai/ground/gun/*` 只引用、`crew/*` 未碰（核对 diff 属实）。
- 本审查环境复跑：`test_turret_pure.sh` 69 过 0 失败，`--mutate` 29/29；容器第 33 轮 156/0 采信日志，本环境没有复跑。
- 卡 §8 各条核对：
  - H1 `hold`：只 `claim`，不改目标。
  - H2：只有不带 who 的旧方法按 HAND；收起时放平炮改走包内 `lay`（不进租约），并先松扳机；`TurretLeaseRules.write` 在 `!active || stowing` 时拒绝，且不改租约；`halt(who) / ceaseFire(who)` 收起中照常放租约。
  - M2：`TurretGroundPort.boreLocal` 用 POCE 的 `toGlobalVector` 量炮膛。
  - L3：`triggerLost` 后当刻松扳机。
  - M3：A3 的 (a)–(d) 四项都有日志，Q-T1 判定为“并入”成立。
  - 以上**都做到了**。
- **结论：修后合。** 无阻断；1 高、3 中。执行者修，修完我复看一次。

**高**
- **AH1 `TurretLiveInteraction` 把点击转给“任何手持物品”的 `useOn`，会在激活炮塔的空格里放方块（TK-022 不变量）。**
  - 场景：炮塔激活时，炮塔方块原来所在的世界格是空的（结构在部件实体里）。玩家手拿方块物品右键耳轴的替身：耳轴的 `use` 不接 → 转给 `BlockItem.useOn(hit = real, UP)` → 在 `real.above()` 这个世界格放下一个方块，而这一格正好在炮塔的搭建空间里。收起写回时，这一格要么被炮塔方块覆盖（玩家的方块消失），要么和写回冲突。TK-022 写明“写回时会抹掉那一格现在的东西”。桶、打火石等的 `useOn` 同理。
  - 修法：只对白名单物品转 `useOn`，目前只有 T0 炮镜物品（`CannonScopeItem`，或一个 `radaraddon:turret_live_use` 物品标签）；其他物品不转，保持原行为。
  - 加容器反例：手拿圆石右键激活炮塔上的耳轴 → 世界里不出现新方块，收起后搭建格不变。

**中**
- **AM1 大炮的 `shots()` 按 24 格内新出现的 CBC 弹实体数计，一次开火出多个弹实体的弹种会被多计。** CBC 的霰弹 / 榴霰弹一发会生成多个弹实体，`shots += left` 就记成多发；B 段 HUD 的发数用 `shots()` 的增量。修法：大炮一次 `fire` 只要 `left > 0` 就记 +1（或以炮膛离开 READY 为准）。加一条纯测试或容器断言。
- **AM2 机关炮的 `shots()` 把“弹匣减少”全算作出膛：玩家手动取下弹匣也会被计成开火。** 修法：只在扳机按住期间（`triggerUntil` 有效）累计减少量，其余时间的减少只更新 `lastAmmo`。
- **AM3 `takeAmmo` 取真弹药没验证（经济类）。**
  - 代码写的是 Create `MountedStorage.getItemHandler()` 的活处理器（`TurretStorageDrops.storages`），按 Create 0.5 的语义，这里的改动在收起时会写回方块。但结果文件写的是“只验了不匹配时不取”。
  - B 段的弹源第一顺序就是它，**B 段合线前必须**在容器里证明以下三点，并写进 B 的验收：
    - 炮塔箱子里放 N 发，`takeAmmo` 取 1 → 拿到 1 发；
    - 收起后，世界里那只箱子剩 N−1；
    - 激活状态下存档重进，也剩 N−1，不刷不丢。

**偏离 ①–⑥ 的裁定**
- ① `groundPort` 对机关炮返回 null：认可。**B 段要注意**：机关炮因此不走 `GroundGunnery`，没有弹道修正，也没有“对准”开火闸。B 要按卡 §7 写明，机关炮用 `bearing` 直接转塔、按住扳机，没有弹道修正。
- ② 大炮的计数法：认可，按 AM1 修。不存档也认可，B 只用增量。
- ③ 机关炮 `fire(who)` 为 true 只表示扳机被接受：认可，B 的发数只看 `shots()`。
- ④ 俯仰按伺服速率走：认可，符合 TK-022“姿态只有伺服”。
- ⑤ A4 用 40 次驱动调用代替 40 个服务端刻：认可，记作“运行已验·近似”。
- ⑥ 装填只对闭合的速射炮闩成立：认可。**B 段要注意**：其他炮闩的 `bore()` 是 UNKNOWN，`GroundGunnery` 不会装填，屏上会一直显示“装填中”。B 要识别这种情况，提示“这种炮闩不支持车组装填”，不能显示成装填中。

**未验项（同意列入运行待验）**：整模组编译；真 VS 下的 `shipOmega / pointVelocity`；`GroundGunnery` 真驱动端口（B 段验）；炮镜物品点激活炮塔上的耳轴（物品在 P3S 分支，修完 AH1 后在 B 段验）；非速射炮闩的大炮。

## 审查返修（执行会话，11-18）
| 项 | 改法 | 验证 |
|---|---|---|
| AH1 | `TurretLiveInteraction` 只对物品标签 `radaraddon:turret_live_use` 里的物品转 `useOn`；标签目前只有 `radaraddon:cannon_scope`（`required: false`）。其他物品不转。SCOPE-M1 的新炮镜要挂激活炮塔上的耳轴，须把自己的物品加进这个标签。 | 容器：手拿圆石点激活炮塔的耳轴 → 周围 5×5×5 格无变化、圆石仍 8 个；同一次点击直接调物品自己的 `useOn`（旧做法）→ 确实多出 1 个方块（已复原），证明反例有效 |
| AM1 | 大炮一次 `fire` 只要有弹实体离膛就记 1 发（`TurretLeaseRules.bigShots`） | 纯测试 + 变异 |
| AM2 | 机关炮弹匣减少量只在扳机按住期间及松开后 2 刻内计数（`TurretLeaseRules.autoShots`，`countUntil`）；手动取弹匣不计 | 纯测试 + 2 个变异；容器 A4 仍是 3 / 3 |
| AM3 | 代码未改，补了证明 | 容器：激活炮塔的箱子里 5 发实心弹 + 5 个药包，`takeAmmo` 取 1 → 拿到 1、剩 4；部件实体存档再读回（`saveWithoutId` → `load`，不加入世界）仍是 4 发 + 5 药包；收起后世界里的箱子 4 发 + 5 药包 |

- 离线：纯测试全过，变异 32 / 32（新增 3 个）。
- 容器（运行已验·容器）：第 35 轮 `161 pass, 0 fail`（[日志](evidence/crew-p3t-a/turret-test-run35-log.txt)）。
- **第 34 轮 160 过 1 败**（[日志](evidence/crew-p3t-a/turret-test-run34-log.txt)）：旧的真按键项"扳手拆卡死残骸"，残骸已拆掉，但地上数到 0 块木板（此前各轮都是 2）。我猜是被玩家捡走，于是让该项把"地上 + 捡进背包"都计入并分别打日志；第 35 轮是地上 2、捡走 0，**猜测没有得到证实，原因未知，未复现**。该步与本次改动的代码路径无关（残骸点击走 `CranePartEntity.handlePlayerInteraction`），先记为偶发，下次再出现时日志能分清木板去了哪。
- 仍没验的：AM3 的"存档重进"是实体存读往返，不是真的退出再进世界；炮镜物品（标签里的正例）不在容器测试模组里，正向转发没有验，留给 B 段。

## 复审（11-18，Opus 5.5 审卡会话；`feat/turret-p3-port@d088e30fd`，代码 `e2d82976b`）
- 本审查环境复跑：`test_turret_pure.sh` 72 过 0 失败，`--mutate` 32/32；`git merge-tree` 对当前整合线无冲突。
- **AH1**：已修。
  - 只对物品标签 `radaraddon:turret_live_use` 转 `useOn`，标签目前只有 `radaraddon:cannon_scope`（`required:false`）。
  - 我另外核了 `CannonScopeItem.useOn`：点到的不是炮座时返回 PASS，不会退回 `BlockItem` 去放方块。所以即使 B 段还没让炮镜认耳轴，点了也不会放出方块。
  - 容器反例（拿圆石点 → 5×5×5 范围内无变化；改回旧做法则多出 1 格）证明这条测试能抓到旧代码的问题。
- **AM1 / AM2**：已修。纯函数 `bigShots`（一次开火只记 +1）和 `autoShots`（只在扳机按住期间及之后 2 刻内计数），新增 3 条变异都被杀。
- **AM3**：已在容器里证明。5 发取 1 → 拿到 1、剩 4；部件实体存 / 读往返后仍是 4；收起后世界里的箱子是 4。这里的“存档重进”是实体级的 `saveWithoutId → load` 往返，不是真的退出再进。**真退出重进列为游戏内必查项**（经济类），B 段合线前在容器里再跑一次真重进更好，但不作为本段的阻挡条件。
- 第 34 轮的那一项失败（扳手拆残骸后地上数出 0 块木板）与本次改动的路径无关；已加了诊断输出，第 35 轮通过。照实记录，可以接受。
- **结论：通过，可以合线。** B 段开工时请带上 A 段审查里给 B 的三点：机关炮没有弹道修正、非速射炮闩要明确提示、`takeAmmo` 要在 B 段做真弹药验收；另外标签里的正例（拿炮镜点耳轴挂上）在 B 段验。
