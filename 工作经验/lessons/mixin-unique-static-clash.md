# 同一目标类的两个 Mixin 用了同名 @Unique 静态字段：互相串用，桥接静默失效

- 状态：SFX-HIT-1 新混入已修，容器真游戏复测通过（11-17）；旧混入是否同病见“待查”。
- 检索词：Mixin @Unique static radar$looked radar$resolved 同名 字段 桥接 反射 不触发 静默

## 现象
SFX-HIT-1 的入水音效：单独打水面道 5/5 上报；整套场景（先打方块再打水）0 次，无任何报错或警告。

## 证据
- 两个新混入 `MixinCannonProjectileHitSfx`、`MixinCannonProjectileHitSfxFluid` 都织进 `AbstractCannonProjectile`，都声明 `@Unique private static boolean radar$looked, radar$warned`。
- 方块命中先发生：前者把 `radar$looked` 置 true；后者以为自己已查找过，`radar$fluid` 永远是 null，直接跳过（`docs/ai/tasks/evidence/sfx-hit1-game-on-20261117.txt` 修后 5 次）。
- 改成每个混入独有的名字（`radar$hsfxHit*`、`radar$hsfxFluid*`…）后整套场景 5/5。

## 规则
- 织进同一目标类的混入，`@Unique` 字段/方法名必须全局唯一：用混入专属前缀，不要用 `radar$looked`、`radar$resolved` 这类通用名。
- `tools/ai/test_hit_sfx.py` 源码检查会列出新混入与同目标其他混入的同名成员。

## 待查（未证实，不是定论）
- 旧的 `MixinAbstractCannonProjectileMunition` 与 `MixinAbstractCannonProjectileTorpedoNet` 同在 `AbstractCannonProjectile` 上，共用 `radar$resolved`/`radar$resolve`/`radar$cl`：按上面的机制，后解析的那个可能永远拿不到方法（弹打弹空爆 / 鱼雷网其一静默失效）。需真游戏复测。

### 怎么验证（给后续任务）
1. 按 TK-017 / `tools/ai/sfx_hit/realgame/` 起容器真游戏（CBC 5.8.2；CBCMS 用整合包同版本 jar）。
2. 在两个混入的 `radar$resolve` 里各加一行一次性 INFO（解析成功 / 方法是否 null）。
3. 场景两种顺序各跑一次：先让 CBC 弹打弹（弹打弹空爆走 Munition），再打 CBCMS 鱼雷网；反过来再跑。
4. 判据：两行 INFO 都出现且方法非 null = 没串用；只出现先触发的那一行、后者功能静默失效 = 串用，按本条规则改名。
