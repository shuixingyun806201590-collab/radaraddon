package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** 已加载的加成手办。不扫世界，不调用 getBlockEntity。 */
public final class DsFigurineLuckyIndex {

	private static final List<DsFigurineLuckySpot> SPOTS = new ArrayList<>();
	private static final double RADIUS_SQ = (double) DsFigurinePlaque.RADIUS * DsFigurinePlaque.RADIUS;

	private DsFigurineLuckyIndex() {}

	public static void sync(DsFigurineBlockEntity be) {
		if (be == null || be.getLevel() == null || be.getLevel().isClientSide()) {
			return;
		}
		remove(be);
		Level level = be.getLevel();
		if (!(level instanceof ServerLevel)) {
			return;
		}
		if (be.plaqueRare <= 0 || be.plaqueKind <= 0 || be.plaqueKind > 3) {
			return;
		}
		DsFigurineLuckySpot spot = new DsFigurineLuckySpot();
		spot.dim = level.dimension().location().toString();
		spot.x = be.getBlockPos().getX();
		spot.y = be.getBlockPos().getY();
		spot.z = be.getBlockPos().getZ();
		spot.rare = be.plaqueRare;
		spot.kind = be.plaqueKind;
		SPOTS.add(spot);
	}

	public static void remove(DsFigurineBlockEntity be) {
		if (be == null || be.getLevel() == null || be.getLevel().isClientSide()) {
			return;
		}
		String dim = be.getLevel().dimension().location().toString();
		BlockPos pos = be.getBlockPos();
		for (int i = SPOTS.size() - 1; i >= 0; i--) {
			DsFigurineLuckySpot spot = SPOTS.get(i);
			if (spot.x == pos.getX() && spot.y == pos.getY() && spot.z == pos.getZ() && dim.equals(spot.dim)) {
				SPOTS.remove(i);
			}
		}
	}

	/** 这种加成在 150 格内的最高级。没有就是 0。 */
	public static int level(ServerPlayer player, int kind) {
		if (player == null || kind <= 0) {
			return 0;
		}
		ServerLevel level = player.serverLevel();
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return 0;
		}
		String dim = level.dimension().location().toString();
		int best = 0;
		for (int i = 0; i < SPOTS.size(); i++) {
			DsFigurineLuckySpot spot = SPOTS.get(i);
			if (spot.kind != kind || !dim.equals(spot.dim)) {
				continue;
			}
			if (!level.hasChunkAt(new BlockPos(spot.x, spot.y, spot.z))) {
				continue;
			}
			Vec3 at = center(level, spot);
			double dx = at.x - player.getX();
			double dy = at.y - player.getY();
			double dz = at.z - player.getZ();
			if (dx * dx + dy * dy + dz * dz > RADIUS_SQ) {
				continue;
			}
			if (spot.rare > best) {
				best = spot.rare;
			}
		}
		return best;
	}

	public static int best(ServerPlayer player) {
		int show = 0;
		for (int kind = 1; kind <= 3; kind++) {
			int lv = level(player, kind);
			if (lv > show) {
				show = lv;
			}
		}
		return show;
	}

	private static Vec3 center(ServerLevel level, DsFigurineLuckySpot spot) {
		BlockPos pos = new BlockPos(spot.x, spot.y, spot.z);
		Object ship = VsPhysics.shipAt(level, pos);
		if (ship != null) {
			Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(ship, spot.x + 0.5, spot.y + 0.5, spot.z + 0.5);
			if (world != null) {
				return world;
			}
		}
		return Vec3.atCenterOf(pos);
	}
}
