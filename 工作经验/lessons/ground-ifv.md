# 地面 AI 步战车：AI 操纵重型机炮遥控武器站（GV-15）

- 状态：离线台架已验；游戏内未验
- 适用范围：`GroundRcwsGun`、`GroundRcwsAim`、`GroundGunPort` 导弹接口、`GroundPlanner`（missile）、`GroundTacRules.ifv()`、`RcwsHeatGuide.launch`、`RcwsStationBlockEntity.clearLock`、`ground_blueprints/ifv.nbt`；2026-11-03
- 检索词：步战车 IFV 武器站 RCWS 重型机炮 heavycannonweaponstation 反坦克导弹 HEAT 锁定 lockAlongSight fireHeat owner null aimWorld 瞬间 限速 扫视 GunPodBallistics
- 来源：[GV-15 卡](../../docs/ai/tasks/2026-11-03-gv15-ifv-rcws.md)

## 事实
- `aimWorld(yard, yaw, pitch, false)` 瞬间到位、不带稳定：移动的船上每拍都要重发；AI 自己限速（`GroundRcwsAim` 方位 45°/s、俯仰 30°/s），不然炮塔一帧甩到身后，玩家看不到它在转。
- 世界角约定：yaw 0 = +Z、正向 −X（`atan2(-x, z)`），pitch 正 = 低头（`asin(-y)`）；战术层航向 = `atan2(x, z)` = −yaw。
- 锁定（`lockShip > 0`）时 `steer` 无视指令方向、对准锁定点；锁存在 NBT。AI 瞄准前要清掉玩家留下的锁和激光（`clearLock` / `toggleLaser`）。
- `RcwsHeatGuide.launch` 原来 owner == null 直接失败 → AI 发不出导弹；改成无主人构造。锁定模式导弹自导（tag 里 target_ship + 船内点），发射后可以解锁。
- `fireGun` / `fireHeat` 不返回成败：扣弹才算发出（冷却、船坞坐标、本船挡线都会静默失败）。
- 机炮弹用 `GunPodBallistics.lead`（200 m/s、g 0.025、阻力 0.01、含本船速度），不用旧 400 m/s 模型（GP-1 经验）。
- 仲裁只有"玩家打开了这个武器站的界面"：AI 让出，已发导弹照飞。
- GV-19（用户 11-05"IFV的炮塔好像不会动"）：船上武器站的朝向同步原来只发给打开界面的人（船坞格不广播，防全服刷包）→ AI 转塔时谁都看不见；改为也发给船 192 m 内的玩家（`flushSync` watcher，4 刻节流）。

## 无效 / 注意
- `lockAlongSight` 锁沿炮管第一条非本船的船：中间隔着友车 / 别的船会锁错 → 锁到的不是目标就解锁重来，超时（80 刻）冷却 5 s。
- 自动射手（`DsMountedGuns`）的 0.995 对准门对快速目标偏宽；步战车按目标角尺寸给门（0.25–1.5°）。

## 下次如何验证
`python tools/ai/test_ground_tac.py --only=ifv_foot,ifv_runner,ifv_vehicle,ifv_duel_s1`；`python tools/ai/ifv_blueprint.py check`。游戏内 `/radar_gv3 spawn ifv`、`/radar_gv3 tac status`（"步战车 … 导弹 N（已发 M）武器站 …"）。

## 定位入口
`GroundRcwsGun.aimAt/fire/missile`；`GroundRcwsAim.slew/ready/launched`；`GroundPlanner.plan`（o.missile）；`GroundTactician.tick`（missileBusy）；台架 `GroundTacBench.BenchRcws` / `Missile`。
