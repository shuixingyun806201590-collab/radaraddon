# 玩家 `ship_ai_core`：放上就接管、主人敌我、真实 CBC 炮（含 TAOV 结构炮塔）

- 状态：离线测试过（桩世界跑真实类 + 纯闭环 + 10 变异）；游戏待验（SH-3）
- 适用范围：`ai/ship/`（ShipDriver/ShipPilot/ShipIff/ShipGuns）、`ai/ship/core/`、`menu/ShipCore*`、`network/ShipCoreCommandPacket`；2026-10-29
- 检索词：舰船AI 核心 玩家 接管 敌我 IFF 交战规则 只还击 结构炮塔 cannon_companion ICannonAccess setSpeed 炮座 ordinance_tel 装药 空膛 提前量 单位 Long.MIN_VALUE
- 来源：[SH-3](../../docs/ai/tasks/2026-10-29-sh3-player-ship-ai.md)；`tools/ai/test_ship_ai_player.py`

## 事实与根因
- SH-1/SH-2 的 `ShipDriver.adopt` 只被战役调用，玩家放核心没有任何入口（用户 10-29 log 无 `Ship AI takes`）。现在 `ShipCores.owned` 每 20 tick 列出有主人的核心，`adoptOwned` 接管其所在船；战役单位、TAOV AI 船、无主/停用核心不接。
- TAOV"结构炮塔"= CBC `CannonMountBlockEntity` 炮座 + `cannon_companion` 轴承外壳（只跟随 yaw，不参与瞄准）；TAOV 把炮座鸭子化成 `ICannonAccess`，火控每 tick 往 `taov$getYawInterface/PitchInterface().setSpeed(clamp(-100·误差/20))` 写转速，开火是 `taov$fire(15,true)`+`taov$fire(0,true)`。我们的 `ordinance_tel` 也实现该接口（接口为 null → 直设角）。所以"船上所有炮"= 船坞盒内已加载的 `ICannonAccess` BE，一套驱动通吃。
- TAOV AI 火控用配置 `charge×40` 当初速且样本弹无限装填；我们改为读膛（`MunitionProbe.probeFromPoce`：装药格/tick、弹种 g/drag、炮口），空膛不打、不造弹。
- `solveCbc` 单位：船速要 /20 成格/tick，目标速度保持 m/s（提前量 = v×tof 秒）。测试用真实解算器对拍，两种错单位都能区分。
- 抓到的 bug：`probedAt = Long.MIN_VALUE` 作"未探测"哨兵，`now - MIN_VALUE` 溢出为负 → 永不探测 → 全部"无弹道解"。哨兵用 -1 并显式判断。
- 敌我顺序：自己/主人/同主人核心/豁免 → 同 IFF 码 → TAOV 友军 → 向我开火者 → 战役单位 → 非友 TAOV → 码不同 → 一方无码仅"打无 IFF"开时打。射线上非 HOSTILE 的船一律停火。
- 界面不走主通道：`AbstractContainerMenu` + `ContainerData`（原版同步，值是 16 位，坐标拆高低半）；改设置走 ext 通道一个 C2S 包（协议 6→7），服务端只认主人/OP、12 格内、`ExistingBlockEntities` 取到的核心。

## 无效试法
- 用 `ClientboundContainerSetDataPacket` 直接塞 int 坐标（会被截成 short）。
- 让 TAOV 火控方块代劳（玩家船没有 `AIBlockNetwork` 登记表，火控是否 `running` 由蓝图/界面定，且不读实际装药）。

## 回归保护
- `tools/ai/test_ship_ai_player.py`（桩世界 + 纯闭环 + 变异）、`test_ship_ai.py`（战役行为不变）。
