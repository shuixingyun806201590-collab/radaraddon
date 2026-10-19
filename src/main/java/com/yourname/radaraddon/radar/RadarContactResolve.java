package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.carrier.GhostAircraftRegistry;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.wingman.WingmanContact;
import com.yourname.radaraddon.wingman.WingmanContactRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 船 → 幽灵机 → 僚机。导引头 / 红外 / FCR 共用。顶层类，禁止内部 record。
 */
public final class RadarContactResolve {

	private RadarContactResolve() {}

	@Nullable
	public static Vec3 pos(Level level, long id) {
		if (id == 0L || level == null) return null;
		if (level instanceof ServerLevel sl) {
			var campaign = com.yourname.radaraddon.campaign.CampaignRuntime.unit(sl,id);
            if(campaign!=null&&campaign.alive())return com.yourname.radaraddon.campaign.CampaignIntel.sharedPos(sl,campaign); // observed intel, null when undetected
            var ship = VsShipCache.get(sl, id);
			if (ship.isPresent() && ship.get().pos() != null) return ship.get().pos();
			var ghost = GhostAircraftRegistry.get(sl, id);
			if (ghost.isPresent()) return ghost.get().pos();
			WingmanContact wm = WingmanContactRegistry.get(sl, id);
			if (wm != null) return wm.pos;
			Object vs = VS2ReflectionHelper.getShipById(sl, id);
			if (vs != null) {
				Vec3 p = VS2ReflectionHelper.getShipPos(vs);
				if (p != null) return p;
			}
			return null;
		}
		Object ship = VS2ReflectionHelper.getShipById(level, id);
		if (ship != null) {
			Vec3 p = VS2ReflectionHelper.getShipPosFromShipyard(ship);
			if (p == null) p = VS2ReflectionHelper.getShipPos(ship);
			return p;
		}
		return null;
	}

	@Nullable
	public static Vec3 vel(Level level, long id) {
		if (id == 0L || level == null) return Vec3.ZERO;
		if (level instanceof ServerLevel sl) {
			var campaign = com.yourname.radaraddon.campaign.CampaignRuntime.unit(sl,id);
            if(campaign!=null&&campaign.alive())return com.yourname.radaraddon.campaign.CampaignIntel.sharedVel(sl,campaign);
            var ship = VsShipCache.get(sl, id);
			if (ship.isPresent() && ship.get().vel() != null) return ship.get().vel();
			var ghost = GhostAircraftRegistry.get(sl, id);
			if (ghost.isPresent() && ghost.get().vel() != null) return ghost.get().vel();
			WingmanContact wm = WingmanContactRegistry.get(sl, id);
			if (wm != null) return wm.vel;
			return Vec3.ZERO;
		}
		return Vec3.ZERO;
	}

	@Nullable
	public static AABB box(Level level, long id) {
		if (id == 0L || !(level instanceof ServerLevel sl)) return null;
        var campaign=com.yourname.radaraddon.campaign.CampaignRuntime.unit(sl,id);if(campaign!=null&&campaign.alive()){Vec3 seen=com.yourname.radaraddon.campaign.CampaignIntel.sharedPos(sl,campaign);return seen==null?null:AABB.ofSize(campaign.kind.mobile()||campaign.live()?seen:seen.add(0,campaign.kind.dy/2,0),campaign.kind.dx,campaign.kind.dy,campaign.kind.dz);}
		var ship = VsShipCache.get(sl, id);
		if (ship.isPresent()) {
			double dx = Math.max(4.0, ship.get().dx());
			double dy = Math.max(4.0, ship.get().dy());
			double dz = Math.max(4.0, ship.get().dz());
			return AABB.ofSize(ship.get().pos(), dx, dy, dz);
		}
		var ghost = GhostAircraftRegistry.get(sl, id);
		if (ghost.isPresent()) {
			return AABB.ofSize(ghost.get().pos(), ghost.get().dx(), ghost.get().dy(), ghost.get().dz());
		}
		WingmanContact wm = WingmanContactRegistry.get(sl, id);
		if (wm != null) return wm.box();
		return null;
	}
}
