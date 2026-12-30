package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * TR-5 R1 CBC 弹丸飞行期间的履带格保护（顶层类，服务端主线程）。{@code MixinAbstractBigCannonProjectile} 只拦得住走大炮基类
 * {@code calculateBlockPenetration} 的弹；CBCMS 等自己重写穿甲的弹会直接把方块设成空气（用户 10-29：大部分炮弹一发就把履带格拆了）。
 * 所以按"谁在动方块"拦：任何 CBC 弹丸 tick 期间（{@code MixinCannonProjectileTrackScope} 经反射 {@link #enter} / {@link #exit}），
 * {@code MixinTrackShellGuard} 在 {@code Level.setBlock} 开头问 {@link #blocks}：
 * <ul>
 *   <li>这一排履带完好 → 方块不拆；穿甲弹按 {@link TrackArmor#hit} 扣耐久（同一发同一格只扣一次），非穿甲不伤；</li>
 *   <li>这一排已经断带 / 甩掉 → 照常拆（用户：先打断履带，再被打中才能摧毁这一格）。</li>
 * </ul>
 * WD-1：车轮 / 汽车轮胎 / 起落架机轮格并列按 {@link WheelArmor#protects} 分流（{@link #wheelBlocks}）：轮子还在 → 不拆、穿甲扣车轮耐久；
 * 轮子早已打飞（只剩支柱）→ 照常拆。
 * GT-1 R1：巨型履带部件格永远护住（{@link #giantBlocks}）。
 */
public final class TrackShellScope {
	private static Entity current;
	private static int depth;
	private static Thread owner;
	/** enter 时的 gameTime：弹丸 tick 里抛异常没走到 exit 时，下一个 tick 自动作废（不会一直拦着玩家拆履带）。 */
	private static long tickAt;
	private static long lastKey = Long.MIN_VALUE, lastDestroyed = Long.MIN_VALUE;
	// Match removal attempts to successful writes, including nested neighbor updates.
	private static final java.util.Set<Long> removals = new java.util.HashSet<>();

	private TrackShellScope() {}

	/** CBC 弹丸 tick 开头（反射调用，签名只用原版类型）。 */
	public static void enter(Entity projectile) {
		if (projectile == null || projectile.level().isClientSide) return;
		long now = projectile.level().getGameTime();
		if (depth > 0 && (owner != Thread.currentThread() || tickAt != now)) depth = 0;
		if (depth == 0) {
			removals.clear();
			tickAt = now;
			owner = Thread.currentThread();
			current = projectile;
		}
		depth++;
	}

	/** CBC 弹丸 tick 结尾。 */
	public static void exit() {
		if (depth <= 0 || owner != Thread.currentThread()) return;
		if (--depth == 0) {
			removals.clear();
			current = null;
			owner = null;
		}
	}

	/** {@code Level.setBlock} 开头：只在 CBC 弹丸 tick 里（同一线程）才往下查，平时一个字段比较。 */
	public static boolean active() {
		return depth > 0 && owner == Thread.currentThread();
	}

	public static boolean active(Level level) {
		return active() && current != null && current.level() == level && level.getGameTime() == tickAt;
	}

	/** Called from the existing successful setBlock hook, never for a denied write. */
	public static Entity broken(ServerLevel level, BlockPos pos) {
		if (!active(level) || !removals.remove(pos.asLong())) return null;
		BlockState after = level.getBlockState(pos);
		return after.isAir() || after.liquid() ? current : null;
	}

	/** true = 这次把履带格换掉的 setBlock 要拦下（已按弹种扣过耐久）。 */
	public static boolean blocks(Level level, BlockPos pos, BlockState next) {
		Entity p = current;
		if (p == null || level == null || level.isClientSide || pos == null) return false;
		if (p.level().getGameTime() != tickAt) {
			depth = 0;
			current = null;
			owner = null;
			return false;
		}
		BlockState cur = level.getBlockState(pos);
		if (p.level() == level && !cur.isAir() && !cur.is(next.getBlock())
				&& com.yourname.radaraddon.eventplatform.EventHullGuard.blocks(level, pos, p)) return true;
		if ((next.isAir() || next.liquid()) && !cur.isAir() && !cur.liquid() && p.level() == level)
			removals.add(pos.asLong());
		if (WheelArmor.isWheelBlock(cur)) return wheelBlocks(level, pos, next, p);
		if (!TrackArmor.isTrack(cur) || TrackArmor.isTrack(next)) return false;
		if (GiantArmor.isGiant(cur)) return giantBlocks(level, pos, p);
		BlockEntity be = level.getBlockEntity(pos);
		if (!(be instanceof TrackBlockEntity t)) return false;
		// 同一发还在同一格上（这一发刚把履带打断）：照样护住，不让同一发接着把这一格拆掉
		long key = 31L * p.getId() + pos.asLong();
		if (key == lastKey) return true;
		if (t.rowState() != TrackDamage.OK) {
			// TR-5 R1 照常拆：放"履带格被打烂"那一声（同一发同一格一次；不占 lastKey，那是护格用的）
			if (key != lastDestroyed && level instanceof ServerLevel sl) {
				lastDestroyed = key;
				TrackDamageFx.destroyed(sl, TrackDamageFx.world(level, pos, Vec3.atCenterOf(pos)));
			}
			return false;
		}
		lastKey = key;
		boolean big = !p.getClass().getName().toLowerCase(java.util.Locale.ROOT).contains("autocannon");
		int round = TrackArmor.roundOf(p, big);
		if (round >= 0) TrackArmor.hit(level, pos, p.position(), round, !big && TrackArmor.fast(p), p.getDeltaMovement().scale(20.0));
		return true;
	}

	/**
	 * GT-1 R1 巨型履带部件格：永远不拆（拆一格整个部件跟着没了；断带 / 甩掉以后也不拆）；穿甲弹按 {@link TrackArmor#hit} 打一次
	 * （同一发同一格只一次；同一发横穿 4 格宽由主块按同 tick 同一点去重）。
	 */
	private static boolean giantBlocks(Level level, BlockPos pos, Entity p) {
		long key = 31L * p.getId() + pos.asLong();
		if (key == lastKey) return true;
		lastKey = key;
		boolean big = !p.getClass().getName().toLowerCase(java.util.Locale.ROOT).contains("autocannon");
		int round = TrackArmor.roundOf(p, big);
		if (round >= 0) TrackArmor.hit(level, pos, p.position(), round, !big && TrackArmor.fast(p), p.getDeltaMovement().scale(20.0));
		return true;
	}

	/**
	 * WD-1 车轮 / 汽车轮胎 / 起落架机轮格（顺序照履带）：同一发还在同一格上 → 照样护住；不受保护（轮子早已打飞、只剩支柱）→ 照常拆；
	 * 受保护 → 穿甲弹按 {@link WheelArmor#hit} 打一次（同一发同一格只一次），方块不拆。
	 */
	private static boolean wheelBlocks(Level level, BlockPos pos, BlockState next, Entity p) {
		if (WheelArmor.isWheelBlock(next)) return false;
		long key = 31L * p.getId() + pos.asLong();
		if (key == lastKey) return true;
		if (!WheelArmor.protects(level, pos)) return false;
		lastKey = key;
		boolean big = !p.getClass().getName().toLowerCase(java.util.Locale.ROOT).contains("autocannon");
		int round = TrackArmor.roundOf(p, big);
		if (round >= 0) WheelArmor.hit(level, pos, p.position(), round, !big && TrackArmor.fast(p), p.getDeltaMovement().scale(20.0));
		return true;
	}
}
