package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * GT-1 R1 巨型履带部件格挨打（{@link TrackArmor#hit} / {@link TrackArmor#heat} 认出巨型部件后转到这里；顶层类，服务端）。
 * 规则同普通履带：只吃大炮穿甲 / 机炮穿甲 / 破甲射流（{@link TrackDamage#damage}，巨型没有侧裙）；部件格永远不拆（爆炸 / CBC 弹丸 /
 * 本模组破坏都护住：拆一格整个部件就没了）。命中点换成船坞坐标后交给这条履带的主动轮主块（{@link GiantSprocketBlockEntity#applyHit}）；
 * 部件还没成形（没有主块）→ 不伤，只护住方块。
 * 2026-12-13：RPG 直击 HE / HEAT 经 {@link #rpgImpact} 复用此损伤流程；HE 爆炸波及仍免疫。
 */
public final class GiantArmor {
	private GiantArmor() {}

	/** 巨型部件格。 */
	public static boolean isGiant(@Nullable BlockState s) {
		return s != null && GiantParts.kindOf(s) != null;
	}

	/** 一发穿甲打在巨型部件格 {@code pos}（船坞坐标）上；{@code at} = 命中点（船坞或世界坐标）。返回 true = 巨型部件格（已处理，方块不拆）。 */
	public static boolean hit(Level level, BlockPos pos, @Nullable Vec3 at, int round, boolean fast) {
		if (level == null || level.isClientSide || round < 0 || !isGiant(level.getBlockState(pos))) return false;
		GiantSprocketBlockEntity sp = GiantParts.master(level, pos);
		if (sp == null) return true;
		sp.applyHit(local(level, pos, at, 4.0), TrackDamage.damage(round, fast, false), round == TrackDamage.HEAT, round == TrackDamage.AUTO_AP, false);
		return true;
	}

	/** 本模组破甲射流打穿了这一格：{@code entry} = 射流进这一格的点（船坞坐标；null / 不在这格边上 = 格中心），按打在什么上算（同穿甲）。 */
	public static boolean heat(Level level, BlockPos pos, @Nullable Vec3 entry) {
		return warhead(level, pos, entry, true);
	}

	/** RPG 直接命中：沿用原生破甲损伤量 / 部位判定；HE 只换命中效果，爆炸波及仍由 TrackExplosionGuard 免疫。 */
	public static boolean rpgImpact(Level level, BlockPos pos, @Nullable Vec3 entry, boolean heat) {
		return warhead(level, pos, entry, heat);
	}

	private static boolean warhead(Level level, BlockPos pos, @Nullable Vec3 entry, boolean heat) {
		if (level == null || level.isClientSide || !isGiant(level.getBlockState(pos))) return false;
		GiantSprocketBlockEntity sp = GiantParts.master(level, pos);
		if (sp == null) return true;
		Vec3 c = Vec3.atCenterOf(pos);
		Vec3 p = entry != null && entry.distanceToSqr(c) <= 0.76 ? entry : c;
		sp.applyHit(p, TrackDamage.damage(TrackDamage.HEAT, false, false), heat, false, false);
		return true;
	}

	/** 命中点 → 船坞坐标：离格中心远（世界坐标）就按这格所在的船换回去；换不回 / 不在船上 = 格中心。 */
	static Vec3 local(Level level, BlockPos pos, @Nullable Vec3 at, double maxSq) {
		Vec3 c = Vec3.atCenterOf(pos);
		if (at == null) return c;
		if (at.distanceToSqr(c) <= maxSq) return at;
		Object ship = VsPhysics.shipAt(level, pos);
		Vec3 l = ship == null ? null : VsPhysics.pointToLocal(ship, at, false);
		return l != null && l.distanceToSqr(c) <= maxSq ? l : c;
	}
}
