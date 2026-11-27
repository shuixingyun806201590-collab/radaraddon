# HSE-FLY-1 审查 R1（Claude，对 0901b05fc）——驳回，修后再审
结论：**必修 1 项，会使整个功能静默关闭**；其余读码未见阻断。台架 B 按约定在 A 步停下，编译/启动/回归尚未执行。

## 必修 M1：`MixinServerLevelChunkFreeTick` 两个 @Redirect 都织不进去
- 证据（台架 B，javap 读 Forge 1.20.1-47.2.0 的 official 与 srg jar）：`ServerLevel.tick` 里 `entityTickList.forEach` 的合成方法是
  `private void lambda$tick$6(net.minecraft.util.profiling.ProfilerFiller, net.minecraft.world.entity.Entity)`，SRG 名 `m_184063_`，**非 static**，描述符
  `(Lnet/minecraft/util/profiling/ProfilerFiller;Lnet/minecraft/world/entity/Entity;)V`。
- 现代码：`desc=/^\(Lnet\/minecraft\/world\/entity\/Entity;\)V$/` 不匹配；且 handler 写成 `(DistanceManager, long, Entity)`——@Redirect 捕获外层方法参数必须按顺序从第一个起，不能跳过 `ProfilerFiller`。两处 `require=0` → 静默不织入 → `ChunkFreeHookAudit` 缺 TICK 位（4）→ `serverReady=false` → 所有武器照旧停在出生点。
- 改法（两处同改）：
  - 方法选择器的 desc 改为 `/^\(Lnet\/minecraft\/util\/profiling\/ProfilerFiller;Lnet\/minecraft\/world\/entity\/Entity;\)V$/`；
  - handler 签名改为 `(DistanceManager manager, long chunk, net.minecraft.util.profiling.ProfilerFiller profiler, Entity entity)`。
- 这类“凭记忆写合成方法签名”的地方，交付前请自己用 `javap -p -s` 对 srg jar 核一遍并把原文贴进报告；卡 §5 已要求不得声称未做的验证。

## 已核对无误（台架 B 读字节码）
- SRG 名：`Projectile.onHit`=`m_6532_(HitResult)`、`Entity.isAlwaysTicking`=`m_142389_()`、`shouldBeSaved`=`m_142391_()`、`DistanceManager.inEntityTickingRange`=`m_183913_(J)`。
- `TransientEntitySectionManager` 主类直接调用 `EntityAccess.isAlwaysTicking` 3 处（另 `$Callback` 2 处），客户端自检阈值 ≥3 成立。
- 47.3.32 的 srg jar 台架暂无，以上按 47.2.0；卡验收 0 仍待在 47.3.32 上复核。

## 读码意见（非阻断，随 M1 一并处理或答复）
1. `ChunkFreeWeapons.tick` 的触地分支：非 `Projectile` 的标签实体直接 `discard()` 且只计 `visualPending`——与卡 §3-D-3 的“留桩并在交付说明写明”一致，接受；VIS-1 合入后补发事件包。
2. `MixinEntityChunkFree.shouldBeSaved` 每次调用做一次 `getChunkNow`：存盘路径低频，可接受。
3. `tags()` 的防漏只检查了“在 `chunkload_weapons` 而不在两标签”的类型；卡 §3-A 要求的是“本模组全部 `Projectile` 类型”。运行时 `join` 里对未标记的 `Projectile` 有补充 WARN，离线脚本 `check_chunk_free_weapon_tag.py` 是否覆盖全部注册类型，请在报告里写明覆盖口径。
4. `RiderChunkGate.chunkFree()` 只认栈顶为 CHUNKFREE：武器 tick 内再嵌套 tick 其他实体时那段读取恢复原版——符合“只限本体”的要求，接受。
5. 报告里的“79 个实体类型标签”：请附与基线 `chunkload_weapons` 展开后的逐项对照（多/少各是谁、为何）。

## 下一步
修 M1 → 推送 → 审查方让台架 B 继续：整包编译、进世界读 `/radar_vsahead` 的 `[HSE-FLY-1] ready/hooks`（服务端期望掩码 63）、未生成区块内带初速导弹 5 tick 的最小回归（对照基线）。通过后再跑卡上 14 条验收。
