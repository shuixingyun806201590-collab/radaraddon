# HSE-FLY-1 审查 R2（Claude，对 77647aa1a）——编译不过，修后再审
- R1 的 M1 已确认修好（台架 B 读码：两个 @Redirect 的 desc 为 `(ProfilerFiller;Entity)V`，handler 为 `(DistanceManager, long, ProfilerFiller, Entity)`）。
- **台架 B 整包 `compileJava` 失败，1 个错误**（原文）：
  ```
  src/main/java/com/yourname/radaraddon/mixin/MixinProjectileChunkFreeHitSrg.java:11: error: Could not locate @Invoker target m_6532_ in target net.minecraft.world.entity.projectile.Projectile
      @Override @Invoker(value="m_6532_", remap=false)
  ```
  原因：开发环境编译期 classpath 是 official 映射，`Projectile` 上只有 `onHit`；Mixin 注解处理器对 `@Invoker` 是硬校验（不像 `@Inject` 的 `require=0` 可以缺）。本工程没有可用的 refmap（实机日志：`Reference map 'mixins.radaraddon.refmap.json' … could not be read`），全工程也没有任何 `@Invoker/@Accessor`（`mixin/client/MixinParticleEngineParticles` 的注释记录了同类问题），现有做法是 `ObfuscationReflectionHelper`（11 个文件在用）。

## 必修 M2：去掉两个 `@Invoker` mixin，改用工程既有做法
- 删除 `MixinProjectileChunkFreeHitMoj`、`MixinProjectileChunkFreeHitSrg`、`world/ChunkFreeHitAccess`，以及 `mixins.radaraddon.json` 里的两项和 `RadarMixinPlugin.shouldApplyMixin` 中为它们写的分支。
- `world/ChunkFreeWeapons`：`private static java.lang.reflect.Method ON_HIT;` 在 `startup(ServerAboutToStartEvent)` 里
  `ON_HIT = ObfuscationReflectionHelper.findMethod(Projectile.class, "m_6532_", HitResult.class);`（该工具在开发环境自动把 SRG 名映射回 official，生产环境直接用 SRG 名；内部已 `setAccessible(true)`）。成功则 `ChunkFreeHookAudit.mark(ChunkFreeHookAudit.HIT)`，抛 `UnableToFindMethodException` 则不置位 → `serverReady=false` 并 WARN（保持“缺一处即整体关闭”）。
- 触地处改为 `ON_HIT.invoke(e, hit)`；`InvocationTargetException` 解包后按原逻辑处理（记数、`discard()` 该实体，不让一个弹种的异常拖垮整个 tick 循环）。
- `RadarMixinPlugin.auditChunkFree` 里 HIT 位的判定相应移除。
- 交付前请至少在本机对改动涉及的类做一次真实编译，或明确写“未编译”；这是第二次在未编译的情况下提交。

## 下一步
修 M2 → 推送 → 台架 B 继续：整包编译、进世界读 `[HSE-FLY-1] ready/hooks`（服务端期望掩码 63）、未生成区块内带初速导弹 5 tick 最小回归（对照基线）。
