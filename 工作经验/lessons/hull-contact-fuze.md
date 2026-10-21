# KH-38 / 巡航弹碰到 VS 船不炸、穿船而过

2026-10-21，用户报"KH38和巡航导弹会"（明确说不是机动问题）。源码契约 `test_hull_contact_fuze.py` 24 项通过；编译由 Grok 打包时做，实机待验。

## 原因（按影响排序）
1. 箭矢命中测试是 prev→next 对**当前位姿**的船做 clip。迎头或横穿时，船本 tick 移动的距离不在这段里，薄船壳会落在两次采样之间。
2. KH-38 和吊舱绑定的弹被剥掉 `target_ship`，也不登记 `MissileGuidanceSystem`，所以雷达那条 `ShipAimContact` 扫掠从来不跑。
3. 舰队弹的 `onHitBlock`/`onHitEntity` 不调 super。弹头拒爆时（`NavalWarhead` 在未武装时静默 return、`BombexplodeProcedure` 的各道闸门）弹保持全速继续飞。
4. 目标 AABB 内任意实体（甲板上的人或怪）都会触发 12 tick 的 AABB 穿越 noclip，而穿越只靠单点体素检查结束。每 tick 4–8 格的速度会整段跨过 1–2 格的船壳。

## 修复
- `munition/HullContactFuze`（顶层类），挂在 `CruisemissiletansheEntity.tick` 的 `super.tick()` 之后，面包巡航弹和全部舰队弹都继承。
  - 只在服务端、实时世界、已武装时运行；跳过发射舰。
  - 对附近每条船，在该船坐标系里取路径：起点加上船本 tick 的位移（`pointVelocity/20`，含自转），终点多看一 tick。
  - 用 `clipShip` 只测真实体素，命中后交回弹自己的 `onHitBlock`，所以本舰、诱饵、武装这些判定仍然生效。
- 舰队弹 `stopDud`：真实命中但没炸、也没被移除时，按哑弹 discard（记 `dud_stop`）。以下三种情况不处理：Runtime 接管的撞击、爆点在本舰体素内、已经炸了。
- `shouldIgnoreVlsAabbHit`：实体命中只认 VS 碰撞实体。`tickLaunchNoclip` 改用 `ShipAimContact.sweep` 扫掠来结束穿越，并把弹退到船壳前 0.5 格，让下一 tick 走正常撞击。

## 不要做
- 不要用船的大 AABB 判定命中，也不要直接在 AABB 面上起爆；空盒子会让弹在盒面上来回抖。
- 不要为了"修坐标"去 pin 或 discard CBC/TAOV 的炮弹（见飞行弹坐标那张经验卡）。

## 待验
- VS 的船位姿在实体 tick 时是本 tick 还是上一 tick 的，未实测。若是上一 tick，平移项会差一 tick，靠多看的那一 tick 兜底。
- 实机验收：KH-38 迎头和侧向打航行中的船；巡航弹打转向中的船；甲板上有玩家时打船。
