# 近卫坦克接续、移动爆反与殉爆

- 任务：[GUARD-RETARGET-REAR](../../docs/ai/tasks/2026-12-13-guard-retarget-rear.md)。原创造主人资产攻击/连壳修复见[火控](guard-tank-combat.md)。
- 检索：打完回正 最近下个目标 车尾四块 炮塔爆反 无效殉爆 炸飞炮塔 RPG断履带 同船号重生误删。

## 根因与不变量

1. 目标失效不能等旧 `nextScan`，也不能沿旋转游标跳过最近目标。失效同 tick 启动最近排序搜索，每 tick 8 次候选视线、整轮最多32；跨 tick 按已查**身份**去重，不能记会因死亡而漂移的列表下标。换敌人保留同一枪和装填截止，但重置射击确认。
2. `GroundGunnery.hold` 是旧 T72 行军回正。Guard 单独 `holdCurrent`：清旧射解/稳定计时，直接保持炮座实测局部偏航/俯仰；装填和炮口继续更新。不要用虚拟远点模拟停炮。
3. N90M 原胶盒 `[5,-1,-2 → 6,2,2)` 的 minY 收至0，恰好排除 `(5,-1,z=-2,-1,0,1)`。59上层壳+2锚点支撑=61，四格车尾仍在车体。其他胶盒/非胶NBT不变；旧车须重新生成。
4. 结构化爆反已不在 `Level` 原坐标。ERA 必须从当前 Create/TAOV 构件的真实方块/碰撞形状、实时变换中命中，再用 native `setBlock` 单次消耗和同步。仅ERA的裸结构也要索引；已消耗AIR不能留在旧球形装甲代理里。CBC与RPG共享此入口，先遮挡再消耗。
5. 三种终结入口先持久锁死、停驾驶/武器/APS、归零 manager 与黑板HP，再快照弹塔、复用 `ShellrackexplodeProcedure`。实际 VS inertiaMass 与原 TAOV initialMass/deadline 判HP，不采用失败时100吨兜底值；状态更新/卸载/行政删除不是致命受击。
6. Native 炮座/companion 的 `remove → disassemble` 会还原方块。须在炮座实际替换前捕获当前炮管和关联外壳，先成功生成惰性残骸，再清精确原生链接并退役原构件。残骸无服务器BE、库存或武器，使用履带轮同类地面探测、重力/旋转/碰撞；带数量/尺寸/寿命边界，卸载时间计入寿命。
7. TAOV原生 `scheduleCrash` 和外层 NO_MASS 都排 `this::discard`。近卫死亡由身份校验队列回收；应取消两个原生残留，并单次保留原生击杀/配置战利品与保护结算。回池 RETURN 必须通过 `GroundShipReset.pooled` 清 LIVE/PENDING；仅比船号/船对象与每秒 pooled 缓存挡不住同船换模板。
8. RPG 的旧4格删块绕过履带损伤。允许的直接HE/HEAT命中先给 native TrackArmor/GiantArmor，超预算支撑也伤带；被选履带格永不直接删支撑，断后不重复掉落。HE邻格免疫、普通4格/24抗爆预算、ERA/笼网截止保留，核心回调也必须过保护门。

## 可复核证据

[接敌](../../tools/ai/guard_retarget_20261213/README.md)、[保持角度](../../tools/ai/guard_cannon_hold_20261213/README.md)、[胶差集](../../tools/ai/guard_turret_rear_20261213/README.md)、[ERA](../../tools/ai/contraption_era_20261213/README.md)、[履带](../../tools/ai/rpg_track_damage_20261213/README.md)、[死亡/池重用](../../tools/ai/guard_casualty_20261213/README.md)、[物理弹塔](../../tools/ai/turret_blowoff_20261213/README.md)。旧源码反例必须成功编译后行为失败；不得用手写接口或计数器冒充真实游戏物理。完整Gradle在发行包下载前受阻，专用服/客户端渲染、封装和部署仍须原机验收。
