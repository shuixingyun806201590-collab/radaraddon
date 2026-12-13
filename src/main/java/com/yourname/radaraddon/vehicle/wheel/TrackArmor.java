package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * TR-4 履带只吃穿甲（用户 10-29：大炮穿甲弹、机炮穿甲弹、破甲射流；爆炸 / 破片 / 机枪弹 / 火焰不伤）。顶层类，服务端。
 * <ul>
 *   <li>{@link #roundOf}：按弹丸实体的注册名 + 类名认弹种（CBC / CBCMS / cbc_at / 本模组），认不出来的一律不伤；</li>
 *   <li>{@link #hit}：命中点（船坞坐标，在方块面上）→ 从哪个面进来（外侧面 + 装着侧裙 = 先过侧裙）→ 往里 2 px 按侧视图分部位
 *       （{@link TrackDamage#part}）→ 扣耐久（{@link TrackBlockEntity#applyHit}）。命中点是世界坐标时先换回船坞坐标；</li>
 *   <li>{@link #heat}：本模组破甲射流（{@code WeaponDestructionService} 里打穿的格）按打在履带板上算；TR-6 H R1 ③ 带射流进这一格的点
 *       （按它找打在哪块板上）。</li>
 * </ul>
 * CBC 那边经 {@link TrackArmorBridge} 按类名反射调用（外部 Mixin 不硬引本模组实现）。
 * GT-1 R1：巨型履带部件格也算履带格（{@link #isTrack}），{@link #hit} / {@link #heat} 转给 {@link GiantArmor}（整条损伤记在主动轮主块）。
 * 2026-12-13：RPG 弹头直击另经 {@link #rpgImpact} 接原生损伤；其中 HE 的直击例外不扩大到爆炸波及 / CBC 高爆弹。
 */
public final class TrackArmor {
	private TrackArmor() {}

	public static boolean isTrack(@Nullable BlockState s) {
		return s != null && (s.getBlock() instanceof TrackBlock || GiantArmor.isGiant(s));
	}

	/** 弹种：{@link TrackDamage#BIG_AP} / {@link TrackDamage#AUTO_AP}（{@code big} = 大口径火炮）；认不出 / 不是穿甲 → −1。 */
	public static int roundOf(@Nullable Entity e, boolean big) {
		if (e == null) return -1;
		String k = key(e);
		if (!TrackDamage.armourPiercing(k)) return -1;
		return big ? TrackDamage.BIG_AP : TrackDamage.AUTO_AP;
	}

	/** 机炮的高速穿甲（脱壳 / 尾翼稳定脱壳）。 */
	public static boolean fast(@Nullable Entity e) {
		if (e == null) return false;
		String k = key(e);
		return k.contains("apds") || k.contains("apfsds") || k.contains("sabot");
	}

	private static String key(Entity e) {
		ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return (e.getClass().getName() + " " + (id == null ? "" : id.toString())).toLowerCase(Locale.ROOT);
	}

	/**
	 * 一发打在履带格 {@code pos}（船坞坐标）上：{@code at} = 命中点（方块面上；船坞坐标，世界坐标会换回来）。
	 * 返回 true = 是履带格（已按穿甲处理，方块不拆）。
	 */
	public static boolean hit(Level level, BlockPos pos, @Nullable Vec3 at, int round, boolean fast) {
		return hit(level, pos, at, round, fast, null);
	}

	/**
	 * 同上，{@code vel} = 弹丸世界速度 m/s（TR-6 H R1：端轮被打掉时按弹的动量打飞，{@link TrackWheelKick}；null = 按默认大口径穿甲）。
	 */
	public static boolean hit(Level level, BlockPos pos, @Nullable Vec3 at, int round, boolean fast, @Nullable Vec3 vel) {
		if (level == null || level.isClientSide || round < 0) return false;
		BlockState s = level.getBlockState(pos);
		if (!isTrack(s)) return false;
		if (GiantArmor.isGiant(s)) return GiantArmor.hit(level, pos, at, round, fast);
		BlockEntity be = level.getBlockEntity(pos);
		if (!(be instanceof TrackBlockEntity t)) return true;
		Vec3 c = Vec3.atCenterOf(pos);
		Vec3 p = at == null ? c : at;
		if (p.distanceToSqr(c) > 4.0) {
			Object ship = VsPhysics.shipAt(level, pos);
			Vec3 local = ship == null ? null : VsPhysics.pointToLocal(ship, p, false);
			p = local != null && local.distanceToSqr(c) <= 4.0 ? local : c;
		}
		Vec3 d = p.subtract(c);
		// 从哪个面进来：离方块中心最远的那一轴
		double ax = Math.abs(d.x), ay = Math.abs(d.y), az = Math.abs(d.z);
		Vec3 n = ax >= ay && ax >= az ? new Vec3(Math.signum(d.x), 0, 0) : ay >= az ? new Vec3(0, Math.signum(d.y), 0) : new Vec3(0, 0, Math.signum(d.z));
		Direction f = s.getValue(TrackBlock.FACING);
		Direction out = CarTireBlock.outboard(s);
		boolean outer = n.x * out.getStepX() + n.z * out.getStepZ() > 0.5;
		boolean skirt = outer && s.hasProperty(TrackBlock.SKIRT) && s.getValue(TrackBlock.SKIRT);
		Vec3 in = p.subtract(n.scale(2.0 / 16.0)).subtract(c);
		double sPx = (in.x * f.getStepX() + in.z * f.getStepZ()) * 16.0;
		double yPx = (in.y + 0.5) * 16.0;
		// TU-1 A 负重轮下移：方块里只剩端轮 / 履带板（负重轮圆在 HUB_Y − D）
		int part = TrackDamage.part(t.kind(), t.cellType(), t.endDy(), t.endDz(), t.activeDrop(), sPx, yPx, t.bigCode());
		t.applyHit(part, TrackDamage.damage(round, fast, skirt), p, round == TrackDamage.HEAT, round == TrackDamage.AUTO_AP, vel, round);
		return true;
	}

	/** 本模组破甲射流打穿了这一格（没有命中点）：按打在履带板上（格中心）算。 */
	public static boolean heat(Level level, BlockPos pos) {
		return heat(level, pos, null);
	}

	/**
	 * 同上；TR-6 H R1 ③ {@code entry} = 射流进这一格的点（船坞坐标，{@code DestructionJob.jetEntry}）：按它找打在哪块板上；null / 不在这格边上
	 * = 格中心（照旧）。部位照旧按履带板算。
	 */
	public static boolean heat(Level level, BlockPos pos, @Nullable Vec3 entry) {
		return warhead(level, pos, entry, true);
	}

	/**
	 * RPG 弹头直接命中（2026-12-13）：HE / HEAT 都按既有破甲的履带板伤害处理，交给原生断带 / 铺链 / 甩带流程；
	 * {@code heat} 只区分命中效果。不是爆炸波及入口；HE 邻格仍不伤履带。entry 与 {@link #heat} 一样用船坞坐标。
	 */
	public static boolean rpgImpact(Level level, BlockPos pos, @Nullable Vec3 entry, boolean heat) {
		return warhead(level, pos, entry, heat);
	}

	private static boolean warhead(Level level, BlockPos pos, @Nullable Vec3 entry, boolean heat) {
		if (level == null || level.isClientSide) return false;
		BlockState s = level.getBlockState(pos);
		if (GiantArmor.isGiant(s)) return GiantArmor.rpgImpact(level, pos, entry, heat);
		if (!isTrack(s) || !(level.getBlockEntity(pos) instanceof TrackBlockEntity t)) return false;
		Vec3 c = Vec3.atCenterOf(pos);
		Vec3 at = entry != null && entry.distanceToSqr(c) <= 0.76 ? entry : c;
		t.applyHit(TrackDamage.BELT, TrackDamage.damage(TrackDamage.HEAT, false, false), at, heat);
		return true;
	}
}
