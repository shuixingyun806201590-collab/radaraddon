package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.tac.GroundObs;
import com.yourname.radaraddon.ai.ground.tac.GroundTrack;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * GV-4 游戏侧感知输入：按战役敌我 / 豁免规则（{@link CampaignIntel#exempt}：旁观者、创造模式除非 engage_creative；只打玩家与玩家的 VS 载具，
 * 从不打战役自己的单位）把一拍的候选目标装进 {@link GroundObs}：
 * <ul>
 * <li>步行玩家（不在 VS 载具里、不在空中）：{@link GroundTrack#FOOT}，半径 0.4、高 1.8；</li>
 * <li>玩家的 VS 船（同一艘只记一次）：船底离地面 / 海面 ≤ {@link CampaignIntel#AIR_CLEARANCE} → {@link GroundTrack#VEHICLE}（近岸的船也算），
 * 更高 → {@link GroundTrack#HELI}（低空直升机，感知层再按 heliMaxAgl 过滤；更高的飞机不是坦克的目标）；</li>
 * <li>只收 {@code home} 周围 {@code reach} 格内的（据点作战半径，GV-5 给），其余交感知层按距离过滤。</li>
 * <li>GV-14 视觉 / 听觉输入：{@code conceal}（蹲下 ×0.5、头在树叶 / 高草里 ×0.35、脚边草丛里蹲着再 ×0.5、隐身 ×0.15、暗处（亮度 &lt; 7）
 * ×0.4；载具只算暗处 ×0.6）、{@code firedTick}（{@link GroundNoise}：这个玩家 / 这条船刚开过枪炮）。</li>
 * </ul>
 * 一拍对一个排调一次，结果给排里每辆车。主线程，只读。顶层类。
 */
public final class GroundTacSense {
	private GroundTacSense() {
	}

	/**
	 * @param obs 复用的候选数组（≥ 玩家数即可；满了就截断）
	 * @return 装入的候选数
	 */
	public static int gather(ServerLevel l, double homeX, double homeZ, double reach, GroundObs[] obs) {
		if (!VsPhysics.isLiveLevel(l)) return 0;
		CampaignSavedData d = CampaignSavedData.get(l);
		int n = 0;
		long[] seenShips = new long[obs.length];
		int nShips = 0;
		for (ServerPlayer p : l.players()) {
			if (n >= obs.length) break;
			if (p == null || !p.isAlive() || p.serverLevel() != l || CampaignIntel.exempt(d, p)) continue;
			if (p instanceof net.minecraftforge.common.util.FakePlayer) continue;
			Vec3 at = CampaignIntel.playerPos(p);
			if (at == null || !Double.isFinite(at.x + at.z) || Math.abs(at.x) >= 27_000_000 || Math.abs(at.z) >= 27_000_000) continue;
			if (Math.hypot(at.x - homeX, at.z - homeZ) > reach) continue;
			long ship = CampaignIntel.playerShip(p);
			if (ship > 0 && com.yourname.radaraddon.limb.StalkerCore.bound(ship) != null) continue;
			if (ship == 0 || CampaignIntel.deckPlayer(l, p)) {
				if (ship == 0 && CampaignIntel.airborne(l, p)) continue;
				Vec3 v = p.getDeltaMovement().scale(20.0);
				GroundObs o = obs[n++];
				o.set(p.getId(), GroundTrack.FOOT, at.x, at.y + 0.9, at.z, v.x, v.y, v.z, 0.4, 1.8, 0.0);
				o.conceal = footConceal(l, p, at);
				o.firedTick = GroundNoise.player(p.getId(), l.getGameTime());
				continue;
			}
			boolean dup = false;
			for (int i = 0; i < nShips; i++) if (seenShips[i] == ship) dup = true;
			if (dup) continue;
			Object hull = VsPhysics.shipById(l, ship);
			if (hull == null) continue;
			Vec3 c = VsPhysics.worldPos(hull);
			AABB wb = VsPhysics.worldBounds(hull);
			if (c == null || wb == null) continue;
			double floor = l.getSeaLevel();
			BlockPos b = BlockPos.containing(c);
			if (l.getChunkSource().getChunkNow(b.getX() >> 4, b.getZ() >> 4) != null) {
				floor = Math.max(floor, l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ()));
			}
			double agl = wb.minY - floor;
			int kind = CampaignIntel.airborne(wb.minY, floor) ? GroundTrack.HELI : GroundTrack.VEHICLE;
			double radius = 0.5 * Math.max(wb.getXsize(), wb.getZsize());
			Vec3 v = VsPhysics.pointVelocity(hull, c);
			seenShips[nShips++] = ship;
			GroundObs o = obs[n++];
			o.set(ship, kind, c.x, c.y, c.z, v.x, v.y, v.z, Math.max(1.0, Math.min(radius, 12.0)), wb.getYsize(), Math.max(0.0, agl));
			o.conceal = dark(l, BlockPos.containing(c)) ? HULL_DARK : 1.0;
			o.firedTick = GroundNoise.ship(ship, l.getGameTime());
		}
		return n;
	}

	static final double CROUCH = 0.5, FOLIAGE = 0.35, LOW_COVER = 0.5, INVISIBLE = 0.15, DARK = 0.4, HULL_DARK = 0.6;
	static final int DARK_LIGHT = 7;

	/** GV-14: how hard a player on foot is to see (1 = standing in the open in daylight). Reads only the player's own (loaded) blocks. */
	static double footConceal(ServerLevel l, ServerPlayer p, Vec3 at) {
		double c = 1.0;
		boolean crouch = p.isCrouching();
		if (crouch) c *= CROUCH;
		if (p.isInvisible()) c *= INVISIBLE;
		BlockPos feet = BlockPos.containing(at), head = BlockPos.containing(p.getEyePosition());
		if (!l.isLoaded(head)) return c;
		if (foliage(l.getBlockState(head))) c *= FOLIAGE;
		else if (crouch && foliage(l.getBlockState(feet))) c *= LOW_COVER;
		if (dark(l, head)) c *= DARK;
		return c;
	}

	/** Leaves, grass, flowers, crops, tall plants (bush blocks): things a body hides in. */
	static boolean foliage(net.minecraft.world.level.block.state.BlockState s) {
		return s.is(net.minecraft.tags.BlockTags.LEAVES) || s.getBlock() instanceof net.minecraft.world.level.block.BushBlock;
	}

	/** Sky light with the time of day plus block light under {@link #DARK_LIGHT}: night, a cave, a dark room. */
	static boolean dark(ServerLevel l, BlockPos p) {
		return l.isLoaded(p) && l.getMaxLocalRawBrightness(p) < DARK_LIGHT;
	}
}
