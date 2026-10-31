package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * WD-1 车轮 / 汽车轮胎 / 起落架机轮只吃穿甲（同履带 {@link TrackArmor}：大炮穿甲、机炮穿甲、破甲射流；爆炸 / 破片 / 机枪弹 / 火焰不伤）。
 * 顶层类，服务端。九处履带分流的地方（CBC 桥 / CBC 弹丸作用域 / 爆炸剔除 / 本模组爆炸逐格 / 舰炮穿甲 / RCWS / 战役部件 / CBC 部分伤害）并列按
 * {@link #protects} 分流：保护 → 按 {@link #hit} 扣车轮耐久、方块不拆；不保护（轮子早已打飞、只剩支柱）→ 走原路当普通方块。
 */
public final class WheelArmor {
	/** 13 个车轮方块的注册名（命名空间 radaraddon）。履带（track_light / track_heavy）不在里面。 */
	private static final Set<String> NAMES = Set.of("standard_wheel", "car_tire_small", "car_tire_medium", "car_tire_large",
			"landing_gear_nose", "landing_gear_main", "landing_gear_tail", "landing_gear_flat", "landing_gear_tandem", "landing_gear_pod",
			"landing_gear_nose_big", "landing_gear_main_big", "landing_gear_tail_big");

	private WheelArmor() {}

	/** 是 13 个车轮方块之一（按注册名）。 */
	public static boolean isWheelBlock(@Nullable BlockState s) {
		if (s == null) return false;
		ResourceLocation id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
		return id != null && RadarAddonMod.MOD_ID.equals(id.getNamespace()) && NAMES.contains(id.getPath());
	}

	/**
	 * 这一格要按车轮保护：真实世界（FakeLevel 先 {@code isLiveMinecraftLevel}）、已加载、车轮方块、方块实体是非履带的
	 * {@link WheelBlockEntityBase}，且轮子还在——或正是这一 tick 被打飞的（同一发不再把支柱也拆掉）。打飞以后剩下的支柱 = 普通方块。
	 */
	public static boolean protects(@Nullable Level level, @Nullable BlockPos pos) {
		if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.isLoaded(pos)) return false;
		if (!isWheelBlock(level.getBlockState(pos))) return false;
		return level.getBlockEntity(pos) instanceof WheelBlockEntityBase w && !w.kind().isTrack()
				&& (!w.wheelGone() || level.getGameTime() == w.goneAtTick());
	}

	/**
	 * 一发打在受保护的车轮格 {@code pos}（船坞坐标）上：{@code at} = 命中点（船坞坐标；世界坐标会换回来，同 {@link TrackArmor#hit}），
	 * {@code round} = 弹种（{@link TrackArmor#roundOf}；认不出 = 不伤），{@code vel} = 弹丸世界速度 m/s（打飞方向，null = 不知道）。
	 * 返回 true = 是受保护的车轮格（已按穿甲处理，方块不拆）。
	 */
	public static boolean hit(Level level, BlockPos pos, @Nullable Vec3 at, int round, boolean fast, @Nullable Vec3 vel) {
		if (level == null || level.isClientSide || !protects(level, pos)) return false;
		if (!(level.getBlockEntity(pos) instanceof WheelBlockEntityBase w)) return false;
		Vec3 c = Vec3.atCenterOf(pos);
		Vec3 p = at == null ? c : at;
		if (p.distanceToSqr(c) > 4.0) {
			Object ship = VsPhysics.shipAt(level, pos);
			Vec3 local = ship == null ? null : VsPhysics.pointToLocal(ship, p, false);
			p = local != null && local.distanceToSqr(c) <= 4.0 ? local : c;
		}
		w.applyWheelHit(round, fast, p, vel);
		return true;
	}

	/** 本模组破甲射流打穿了这一格（{@code entry} = 射流进这一格的点，船坞坐标；null / 不在这格边上 = 格中心）：按破甲打一发。 */
	public static boolean heat(Level level, BlockPos pos, @Nullable Vec3 entry) {
		if (!protects(level, pos)) return false;
		Vec3 c = Vec3.atCenterOf(pos);
		return hit(level, pos, entry != null && entry.distanceToSqr(c) <= 0.76 ? entry : c, TrackDamage.HEAT, false, null);
	}
}
