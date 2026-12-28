package com.yourname.radaraddon.ai.ground.body;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * GV-3: queue of AI tank builds (blueprint → VS hull → assembled turret), stepped once per server tick by
 * {@link com.yourname.radaraddon.ai.ground.gun.GroundGunRegistry}. GV-5 calls {@link #request} when it materialises a
 * campaign unit and watches the returned build. Server thread only; cleared on server stop. Top-level class.
 */
public final class GroundTankSpawner {
	static final int MAX_ACTIVE = 4;
	private static final List<GroundTankBuild> ACTIVE = new ArrayList<>();
	private static final List<GroundTankBuild> FINISHED = new ArrayList<>();
	private static final Map<String, GroundBlueprint> CACHE = new HashMap<>();

	private GroundTankSpawner() {}

    /** During construction VS may not have a world box yet, so reserve the turning circle of both hulls. */
    private static double radius(GroundBlueprint b){
        return Math.hypot(Math.max(b.tel.getX()+.5,b.size.getX()-b.tel.getX()-.5),
                          Math.max(b.tel.getZ()+.5,b.size.getZ()-b.tel.getZ()-.5));
    }
    public static boolean reserved(ServerLevel level,GroundBlueprint bp,double x,double z){
        for(GroundTankBuild other:ACTIVE){
            if(other.level!=level)continue;
            if(Math.hypot(x-other.ground.x,z-other.ground.z)<radius(bp)+radius(other.bp)+2)return true;
        }
        return false;
    }

	/** Starts building {@code blueprint} with its turret ring over {@code ground}, nose to {@code headingDeg} (MC yaw). */
	@Nullable
	public static GroundTankBuild request(ServerLevel level, String blueprint, Vec3 ground, double headingDeg) {
		if (ACTIVE.size() >= MAX_ACTIVE) {
            if("s50".equals(blueprint))GroundS50Site.reject(level,ground,GroundS50Site.MAX_ACTIVE);
			return null;
		}
		GroundBlueprint bp = CACHE.computeIfAbsent(blueprint, n -> GroundBlueprint.load(level, n));
		if (bp == null) {
            if("s50".equals(blueprint))GroundS50Site.reject(level,ground,GroundS50Site.SCHEMATIC_MISSING);
			CACHE.remove(blueprint);
			return null;
		}
		if(reserved(level,bp,ground.x,ground.z)){
            if("s50".equals(blueprint))GroundS50Site.reject(level,ground,GroundS50Site.RESERVED);
            return null;
        }
        GroundTankBuild b = new GroundTankBuild(level, bp, ground, headingDeg);
		// GV-9: the T-72 hull comes from the bundled TAOV schematic when TAOV knows it (the old place-and-glue path cannot assemble a
		// gun in this pack: CBC refuses loose cannon blocks to a Create bearing, GV-8). GV-16: the IFVs too — a TAOV pool ship (ai_manager
		// HP / wreck / pool recycling like the T-72) spawned in the air, not blocks placed into the hillside where the old path stood them
		String key = GroundTaovSpawn.keyFor(blueprint);
        boolean available=key!=null&&GroundTaovSpawn.available(key);
        if ("s50".equals(blueprint) && (!bp.stalker()||!available)) {
            GroundS50Site.reject(level,ground,GroundS50Site.SCHEMATIC_MISSING);
            return null;
        }
        if ((bp.unarmed() || bp.guardTank() || bp.stalker()) && !available) return null;
		b.taovKey = available ? key : null;
		b.taov = b.taovKey != null;
		ACTIVE.add(b);
		return b;
	}

	@Nullable
    public static GroundTankBuild airlift(ServerLevel l,String model,Vec3 at,double yaw,String team,java.util.UUID token){
        GroundBlueprint bp=blueprint(l,model);
        if(bp==null || !bp.guardTank() || token==null)return null;
        if(team!=null && team.isBlank())return null;
        var b=request(l,model,at,yaw);
        if(b!=null){
            b.alliedTeam=team;
            b.frontSlug="ai_lift_"+token;
            // Allocate before the carrier can be returned to TAOV. Otherwise a
            // same-tick shootdown can give the falling tank the old aircraft slot.
            // Leave turret assembly and completion callbacks on the usual queue.
            b.tick();
            if(b.shipId<=0){
                ACTIVE.remove(b);
                return null;
            }
        }
        return b;
    }

    @Nullable
    public static GroundTankBuild front(ServerLevel level, Vec3 at, double yaw, String alliedTeam, java.util.UUID token) {
        return front(level,at,yaw,alliedTeam,token,"n54");
    }

    public static GroundTankBuild front(ServerLevel level,Vec3 at,double yaw,String alliedTeam,java.util.UUID token,String model) {
        if(!"n54".equals(model) && !"ifv8".equals(model) && !"n1000".equals(model) && !"s50".equals(model))return null;
        GroundTankBuild build = request(level,model,at,yaw);
        if(build!=null){
            build.alliedTeam=alliedTeam;
            build.frontSlug="ai_front_"+token;
        }
        return build;
    }

    @Nullable
    public static GroundTankBuild ally(ServerLevel level, Vec3 at, String team) {
        return ally(level,at,team,"n90m");
    }
    @Nullable
    public static GroundTankBuild ally(ServerLevel level,Vec3 at,String team,String model){
        return ally(level, at, team, model, 0);
    }

    @Nullable
    public static GroundTankBuild ally(ServerLevel level, Vec3 at, String team, String model, double heading) {
        if (team == null || team.isBlank()) return null;
        GroundTankBuild build = request(level, model, at, heading);
        if (build != null) build.alliedTeam = team;
        return build;
    }

    @Nullable
    public static GroundBlueprint blueprint(ServerLevel level, String name) {
		GroundBlueprint bp = CACHE.computeIfAbsent(name, n -> GroundBlueprint.load(level, n));
		if (bp == null) {
			CACHE.remove(name);
		}
		return bp;
	}

	/** Builds finished since the last call (success or not). */
	public static List<GroundTankBuild> drainFinished() {
		List<GroundTankBuild> out = new ArrayList<>(FINISHED);
		FINISHED.clear();
		return out;
	}

	public static void tick() {
		for (Iterator<GroundTankBuild> it = ACTIVE.iterator(); it.hasNext(); ) {
			GroundTankBuild b = it.next();
			b.tick();
			if (b.done) {
				if ("ifv8".equals(b.bp.name)) {
					com.yourname.radaraddon.ai.ground.ifv.GroundIfvCombat.buildFinished(b.level, b.shipId, b.telYard, b.ok);
				}
				if (b.bp.guardTank()) {
					com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat.buildFinished(b.level, b.shipId, b.telYard, b.ok);
				}
				it.remove();
				FINISHED.add(b);
			}
		}
	}

	public static void clear() {
		ACTIVE.clear();
		FINISHED.clear();
		CACHE.clear();
        GroundS50Site.reset();
	}

	public static boolean ok(GroundTankBuild b) {
		return b.ok;
	}

	public static String result(GroundTankBuild b) {
		return b.result;
	}

	/** GV-8: the hull was made but the turret would not assemble ({@link GroundTurretWhy} code in {@link #turretWhy}). */
	public static boolean turretFailed(GroundTankBuild b) {
		return b.turretFailed;
	}

	public static String turretWhy(GroundTankBuild b) {
		return b.turretWhy;
	}

	public static long shipId(GroundTankBuild b) {
		return b.shipId;
	}

	public static net.minecraft.core.BlockPos telYard(GroundTankBuild b) {
		return b.telYard;
	}

	public static GroundBlueprint blueprintOf(GroundTankBuild b) {
		return b.bp;
	}

	public static ServerLevel level(GroundTankBuild b) {
		return b.level;
	}

	/** GV-5: the build has ended (then {@link #ok} / {@link #shipId} / {@link #telYard} are final). */
	public static boolean done(GroundTankBuild b) {
		return b.done;
	}

	/** IFV8 must not arm while its TAOV hull/mass initialization is still in the bounded spawn queue. */
	public static boolean building(ServerLevel level, long shipId) {
		for (GroundTankBuild build : ACTIVE) {
			if (build.level == level && build.shipId == shipId && !build.done) return true;
		}
		return false;
	}

	/** GV-5: world cells a {@link #request} at {@code ground} would place blocks in (spawn-spot checks before asking for a build). */
	public static List<net.minecraft.core.BlockPos> footprint(GroundBlueprint bp, Vec3 ground) {
		net.minecraft.core.BlockPos o = GroundTankBuild.origin(bp, ground);
		List<net.minecraft.core.BlockPos> out = new ArrayList<>(bp.positions.size());
		for (net.minecraft.core.BlockPos rel : bp.positions) out.add(o.offset(rel));
		return out;
	}
}
