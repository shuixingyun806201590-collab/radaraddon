# CREW-L1 T-72 式转盘自动装弹机（炮塔耳轴炮）

> 省 token 版（用户 11-18）：不审卡、不审代码，最小测试，推送后整合会话直接合。

- 状态：实现完成。编译检查过，离线测试通过，运行待验。
- 来源：[PL-027](../plans/PL-027-crew-autoloader-loader-20261118.md) 用户 11-18 拍板 1–4。整合会话派单给 CREW。
- 执行：CREW（Opus 5.5）。分支 `feat/crew-l1-autoloader`，基于 `feat/turret-scope-rest@7aff503cc`，已合入 `fix/crew-turret-eye`。
- 范围：只做炮塔耳轴上的炮，且只支持闭合式速射炮闩。CBC 车体炮座不在本卡。
- 美术：先用占位方块。[ART-AL1](2026-11-18-art-crew-autoloader.md) 交付零件模型文件后自动换上，不用改代码。

## 1 接口（和 TURRET 11-18 对定）
owner 划分：
- TURRET：端口和殉爆统计。
- CREW：转盘。

用到的接口：
- 装填：`TurretGroundPort.insertItem` / `bore`。
- 租约：`TurretGunPort.hold(ring, CREW, now)`。
- 补弹：`TurretGunPort.stores(ring)`，按句柄身份排除转盘自己。
- 装填角：耳轴 `command(TurretLease.CREW, 角, RATE_MAX)`；到位看 `pitch()` 和 `!elevating()`；限位看 `pitchRange()`。
- 殉爆：走留位方块 side=null 的 ITEM_HANDLER，用 `TurretAmmo.units` 计当量，没有新方块标签。
  - 药筒 `createbigcannons:big_cartridge` 追加进物品标签 `radaraddon:turret_ammo`，以便计入当量。

## 2 设计
- **方块** `radaraddon:crew_autoloader`（方块、物品、方块实体都是新增 ID）。
  - 走 `turret_live` 留在原位：标签末尾追加；激活后形状为空，并开 `dynamicShape()`。
  - 方块本身没有模型（ENTITYBLOCK_ANIMATED），全部由方块实体渲染器画，用 `TurretFrames.renderTurn` 跟着炮塔转，所以不需要 `carried` 状态。
- **存储**：22 个弹丸格 + 22 个药筒格，每格 1 个。
  - 对任何面（包括 side=null）都只暴露一个 ITEM_HANDLER，可插可取。取出是为了让 TURRET 在殉爆后清空。
  - 存档键全部是新增的 `Al*`。
  - 装弹方式三种：漏斗、右键手持弹药、每 20 刻从炮塔其他存储补 1 个。
- **循环**（纯类 `crew/backend/CrewAutoloaderRules`）：约 7 秒一发，台上实测 137 刻。
  - 流程：SELECT（转盘逐格转到所选弹种）→ TO_ANGLE（炮回装填角，默认 0°，夹进俯仰范围）→ LIFT → RAM_SHOT → RAM_CHARGE → RETURN → IDLE。
  - 启动条件：炮塔激活、没在收起、租约在车组手里，并且膛空（或膛里只有弹丸、缺药筒）。未知炮闩一律不启动。
  - 弹只在推入成功后才离开转盘。中途中止（炮塔收起、熄火、租约丢失、炮闩拒收、80 刻内到不了装填角）时，弹都留在原格，不会丢也不会复制。
  - 药筒被拒时，弹丸已经在膛里，下一次循环只补药筒。
- **车组接入**：
  - 有转盘服务的炮，车组自己的定时装填关掉（`CrewAmmoPort` 的 autoloaded）。车组的 `takeAmmo` 本来也只从 Create 挂载存储取，碰不到转盘。
  - TO_ANGLE 到 RAM_CHARGE 期间压住炮手的俯仰，只给装填角；座圈照样跟随目标。
  - HUD 显示原因 12“自动装填中”。
  - `he()` 选择的弹种同步给转盘。
  - 弹药读数里包含转盘里的弹：`ammoStacks` 已经把留位方块算进去。

## 3 结果
- 编译检查：上面 9 个类按全源码路径编译，全量 291 个错误都出在缺 TAOV 的 `CrewTaovBridge`（预期之内），改动的类没有错误。
- 离线：`test_crew_rules.py` 361/361，新增 L1 的 16 条，分层契约仍是 none。按用户 11-18 省 token 的要求，变异测试没跑。
- 运行待验：
  - 真炮塔上完整走一遍循环：膛里装好、转盘少一发、炮管回到原位；
  - 漏斗和右键装弹；
  - 自动补弹；
  - 殉爆后清空；
  - 渲染方向，即推弹杆是否朝向炮。
