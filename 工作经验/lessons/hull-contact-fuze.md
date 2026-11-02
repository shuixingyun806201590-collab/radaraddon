# 导弹碰到 VS 船不炸、穿船而过

2026-10-21，用户报 KH-38、巡航弹穿船（不是机动问题），并要求排查其他武器。`test_hull_contact_fuze.py` 34 项通过；编译待 Grok，实机待验。

## 原因
1. 箭矢命中测试用当前位姿的船做 prev→next 裁剪，没算船本 tick 的位移；迎头或横穿时薄船壳落在两次采样之间。
2. KH-38 和吊舱绑定弹没有 `target_ship`，不跑雷达扫掠。
3. 舰队弹和 Spike 的 onHit 不调 super；弹头未武装或闸门拒爆时直接 return，弹继续全速飞。
4. 甲板上的人或怪会触发 12 tick 的 AABB 穿越 noclip，而穿越只靠单点体素检查结束。
5. `shouldIgnoreImpact` 在以下情况取消撞别船的命中，弹照样穿过去：火箭巢引信未到、哑弹、被诱饵骗走、空空自由落体。Agm1 把船上含水方块当成水面跳过。

## 修复
- `munition/HullContactFuze.sweep`：对每条附近的船，在该船坐标系里取路径（起点加上 `pointVelocity/20`，终点多看一 tick），用 `clipShip` 测真实体素。只在已武装时运行，跳过发射舰。
- 巡航弹家族：在 `CruisemissiletansheEntity.tick` 里直接调自己的 `onHitBlock`。
- 其他自有箭矢：通过 `MixinAbstractArrowMunitionLife` 的 tick RETURN 调 `afterArrowTick`，命中后把弹放到船壳前 0.5 格、清 AABB 穿越，下一 tick 由弹自己的撞击守卫处理。每次接触只处理一次（4 tick），Runtime 接管的弹不碰。
- 哑弹停下：舰队弹和 Spike 用 `stopDud`；`dudOnForeignHull` 只处理别船的船体方块。
- `isEmptyTargetAabbHit` 的实体命中只认 VS 碰撞实体。穿越改为用 `ShipAimContact.sweep` 扫掠结束。近炸 `proximity` 改到目标坐标系里算。
- 已经覆盖、不要动：RCWS、APS、PBK、水雷、鱼雷、开启时的 MunitionRuntime、CBC（炮射导弹见下）。

## 不要做 / 待验
- 不要拿船的大 AABB 当命中，也不要在 AABB 面上起爆。
- VS 位姿在实体 tick 时是本 tick 还是上一 tick 的，未实测；多看的一 tick 兜底。
- 实机待验：KH-38 迎头和侧向打航行中的船；空空弹打飞机；甲板上有人时打船。

## 2026-11-02 炮射导弹（CBC 弹）没伤害
- 证据：CBC 5.8.2 反编译，`FuzedBigCannonProjectile.onImpact` 只在装了引信物品时起爆。炮射导弹自己的近炸要雷达锁，MGS 船体引信要 25 tick 武装（约 150 格），所以不装引信或近距离撞船就是实心弹。
- 修复：`CannonMissileProjectile.onImpact` 内置碰炸，`missile_tick>=2` 起爆；引信物品先判；本舰仍由 ExplosionEvent.Start 守卫取消。测试 `test_cannon_missile_contact.py`。服务端日志未拿到，该玩家的具体原因待核。
