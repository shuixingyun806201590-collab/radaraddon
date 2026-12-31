package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Rear sector selection and burst timing are independent of external stores. */
public final class AiTailGun {

	public static final double RANGE = 200.0;
	public static final int BURST_TICKS = 60;
	public static final int COOL_TICKS = 100;
	public static final float RPM = 450.0f;
	private static final float SHOTS_PER_TICK = RPM / 60.0f / 20.0f;
	private int burstLeft;
	private int coolLeft;
	private float acc;
	public void tick(ServerLevel sl, Object ship, BlockPos worldPosition, long myId) {
		tick(sl, ship, worldPosition, myId, RANGE, BURST_TICKS, COOL_TICKS);
	}

	public void tick(ServerLevel sl, Object ship, BlockPos worldPosition, long myId,
			double range, int burstTicks, int coolTicks) {
		tickTarget(sl, ship, worldPosition, myId, range, burstTicks, coolTicks, 0L);
	}

	/** V2 uses the arbitrated target; zero retains the legacy independent search. */
	public void tickTarget(ServerLevel sl, Object ship, BlockPos worldPosition, long myId,
			double range, int burstTicks, int coolTicks, long assignedTarget) {
		spawned = 0;
		if (sl == null || ship == null || myId == 0L) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		double useRange = range > 1.0 ? range : RANGE;
		int useBurst = burstTicks > 0 ? burstTicks : BURST_TICKS;
		int useCool = coolTicks > 0 ? coolTicks : COOL_TICKS;
		if (coolLeft > 0) {
			coolLeft--;
			return;
		}
		Vec3 center = VS2ReflectionHelper.getShipPos(ship);
		Vec3 nose = VS2ReflectionHelper.getShipNose(ship);
		if (nose == null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (center == null || nose == null || nose.lengthSqr() < 1.0e-8) {
			return;
		}
		nose = nose.normalize();
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		double half = 8.0;
		if (box != null) {
			half = Math.abs(nose.x) * box.getXsize() * 0.5
					+ Math.abs(nose.y) * box.getYsize() * 0.5
					+ Math.abs(nose.z) * box.getZsize() * 0.5;
			if (half < 4.0) {
				half = 4.0;
			}
		}
		Vec3 tail = center.add(nose.scale(-half));
		VsShipCache.CachedShip target = null;
		double best = useRange + 1.0;
		for (VsShipCache.CachedShip other : VsShipCache.all(sl)) {
			if (other != null && assignedTarget > 0 && other.id() != assignedTarget) continue;
			if (other == null || other.id() == myId) {
				continue;
			}
			if (IffRegistry.isFriend(sl, myId, other.id())
					|| com.yourname.radaraddon.campaign.CampaignBodies.airAllies(sl, myId, other.id())) {
				continue;
			}
			if (TaovAllyIff.isSameTeamOrAlly(sl, myId, other.id())) {
				continue;
			}
			Vec3 pos = other.pos();
			if (pos == null) {
				continue;
			}
			double dx = pos.x - tail.x;
			double dy = pos.y - tail.y;
			double dz = pos.z - tail.z;
			double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (dist > useRange || dist < 4.0) {
				continue;
			}
			double fromC = (pos.x - center.x) * nose.x
					+ (pos.y - center.y) * nose.y
					+ (pos.z - center.z) * nose.z;
			if (fromC >= 0.0) {
				continue;
			}
			if (dist < best) {
				best = dist;
				target = other;
			}
		}
		if (target == null) {
			burstLeft = 0;
			acc = 0.0f;
			return;
		}
		if (burstLeft <= 0) {
			burstLeft = useBurst;
			acc = 1.0f;
		}
		acc += SHOTS_PER_TICK;
		if (acc >= 1.0f) {
			acc -= 1.0f;
			spawned = AiNoseGun.engage(sl, ship, myId, AircraftCannonProfile.TWIN,
					center, nose.scale(-1), target.pos(), target.vel(), 0);
			com.yourname.radaraddon.debug.AirCombatProbe.aircraftRounds(true, spawned);
		}
		burstLeft--;
		if (burstLeft <= 0) {
			coolLeft = useCool;
			acc = 0.0f;
		}
	}

	private int spawned;

	public int takeSpawned() {
		int n = spawned;
		spawned = 0;
		return n;
	}
}
