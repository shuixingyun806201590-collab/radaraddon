package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.nav.GroundContact;
import com.yourname.radaraddon.ai.ground.nav.GroundNavBudget;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMap;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.nav.GroundNavRules;
import com.yourname.radaraddon.ai.ground.nav.GroundNavState;
import com.yourname.radaraddon.ai.ground.nav.GroundReservations;
import com.yourname.radaraddon.ai.ground.nav.GroundRoute;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * GV-9 {@code /radar_ai ground goto}: the vehicle drives to the point along a GV-2 route — the same planner the campaign tanks use (slope /
 * step / water / obstacle costs on the terrain, replanning when blocked or stuck) — instead of GV-1's straight line at the point (user 10-31:
 * "不会从较缓障碍物最少的坡上去目标点"). Each tick, as the campaign does it ({@code GroundTacNav.drive}): {@link GroundNavLink#feed} → nav
 * tick → speed cap → {@link GroundNavLink#post}. Own map / reservations / 1 ms budget, separate from the campaign's; a hull the campaign
 * holds is left to the campaign. Server thread, END of the server tick. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundNavGoto {
	/** Orders at a time (reservation slots). */
	static final int MAX = 8;
	/** Same wall-clock cap as the campaign (GroundCampRules.navNanosPerTick). */
	static final long NANOS_PER_TICK = 1_000_000L;
	private static final GroundContact[] NONE = new GroundContact[0];

	private static ServerLevel world;
	private static GroundNavMap map;
    private static final java.util.Map<Integer,GroundNavMap> tracks = new java.util.HashMap<>();
    private static final java.util.Set<Long> frontOrders = new java.util.HashSet<>();
    private static final java.util.Map<String,Integer> spans = new java.util.HashMap<>();
    private static int span(ServerLevel level,String name){
        var bp= com.yourname.radaraddon.ai.ground.body.GroundTankSpawner.blueprint(level,name);
        if(bp==null)return 0;
        int loX=999,hiX=-999,loZ=999,hiZ=-999;
        for(int i=0;i<bp.positions.size();i++){
            var key=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(bp.states.get(i).getBlock());
            if(!"radaraddon".equals(key.getNamespace()) || !(key.getPath().startsWith("track_heavy")
                    || key.getPath().equals("track_giant_road")))continue;
            var p=bp.positions.get(i);
            loX=Math.min(loX,p.getX());hiX=Math.max(hiX,p.getX());
            loZ=Math.min(loZ,p.getZ());hiZ=Math.max(hiZ,p.getZ());
        }
        return Math.max(0,1+Math.max(hiX-loX,hiZ-loZ));
    }
    private static GroundNavMap terrainMap(ServerLevel level,long shipId){
        var model=GroundPilots.modelOf(shipId);
        if(model==GroundModel.N1000) {
            // Separate cache even if another blueprint happens to have the same contact length.
            return tracks.computeIfAbsent(-20,ignored->{
                var terrain=GroundTerrainLevel.of(level);
                if(terrain==null)return map;
                terrain.tracked(20);
                return new GroundNavMap(terrain,new GroundNavRules(model));
            });
        }
        if(model!=GroundModel.T72)return map;
        String name=com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat.model(level,shipId);
        if(name==null||name.isBlank())name="t72";
        int length=spans.computeIfAbsent(name,n->span(level,n));
        if(length<2)return map;
        // The N54's outer guides span the slot even on blueprints with only
        // six heavy contact cells. Do not grant this clearance to wheeled cars.
        int span = "n54".equals(name) ? Math.max(7, length) : length;
        return tracks.computeIfAbsent(span,n->{
            var terrain=GroundTerrainLevel.of(level);
            if(terrain==null)return map;
            terrain.tracked(n);
            var rules=new GroundNavRules(GroundModel.T72);
            rules.crushCost=1.35;
            rules.refresh();
            return new GroundNavMap(terrain,rules);
        });
    }
	private static GroundReservations reservations;
	private static GroundNavBudget budget;
	public static int[] preview(long shipId,double x,double z) {
		GroundNavPilot pilot=PILOTS.get(shipId);
		if(pilot!=null && "giant-through".equals(pilot.intent.why))
            return new int[]{(int)Math.floor(x),(int)Math.floor(z),
                    (int)Math.floor(pilot.goalX),(int)Math.floor(pilot.goalZ)};
        GroundRoute route=pilot==null?null:pilot.route();
		if(route==null || !route.usable())return new int[0];
		int start=route.segmentAt(pilot.follower.progress)+1;
		int n=Math.min(48,route.n()-start);
		if(n<=0)return new int[0];
		int[] points=new int[2*n+2];
		points[0]=(int)Math.floor(x);points[1]=(int)Math.floor(z);
		for(int i=0;i<n;i++){
			int j=start+i*(route.n()-1-start)/Math.max(1,n-1);
			points[2*i+2]=(int)Math.floor(route.x[j]);
			points[2*i+3]=(int)Math.floor(route.z[j]);
		}
		return points;
	}

	private static final Map<Long, GroundNavPilot> PILOTS = new HashMap<>();
	private static final Map<Long, Double> SPEED = new HashMap<>();
	private static final Map<Long, GroundRoute> ROUTE = new HashMap<>();
	private static final Map<Long, Integer> MODE = new HashMap<>();
	private static final GroundNavState STATE = new GroundNavState();

	private GroundNavGoto() {
	}

	/** Starts (or re-aims) a routed drive; null = started, else why not. */
	public static String start(ServerLevel level, long shipId, double x, double z, double speed) {
		return start(level,shipId,x,z,speed,false,false);
	}

	/** Rear deployment only. A manual order must regain the ordinary terrain map. */
	public static String startFront(ServerLevel level,long shipId,double x,double z,double speed){
		return start(level,shipId,x,z,speed,false,true);
	}

	/** An AI travel order. The pilot re-evaluates road eligibility every tick. */
	public static boolean approachFront(ServerLevel level, long id, double x, double z, double speed) {
		if (world != level && !PILOTS.isEmpty()) return false;
		if (!frontOrder(id)) return startFront(level, id, x, z, speed) == null;
		if (world != level) return false;
        GroundNavPilot pilot=PILOTS.get(id);
        if (pilot.model==GroundModel.N1000 && !pilot.arrived() && !pilot.failed()
                && Math.hypot(pilot.goalX-x,pilot.goalZ-z)<1.0) {
            SPEED.put(id,speed);
            return true;
        }
        // Reuse this hull's navigator and its search buffers for successive short legs.
		SPEED.put(id, speed);
		PILOTS.get(id).goTo(x, z);
		GroundNavLink.replanned(id);
		return true;
	}

	public static String travel(ServerLevel level, long shipId, double x, double z, double offRoad) {
		return start(level,shipId,x,z,offRoad,true,false);
	}

	private static String start(ServerLevel level, long shipId, double x, double z, double speed, boolean travel, boolean front) {
		if (!ensureWorld(level)) {
			return "这个维度不能寻路";
		}
		GroundNavPilot p = PILOTS.get(shipId);
		if (front && p != null) return "已有驾驶指令";
		if (!front && p!=null && frontOrders.remove(shipId)) {
            stop(shipId);
            p=null;
        }
        if (p == null) {
			int slot = freeSlot();
			if (slot < 0) {
				return "同时寻路的车已满（" + MAX + "）";
			}
			p = new GroundNavPilot(slot, GroundPilots.modelOf(shipId), terrainMap(level,shipId), reservations);  // GV-10：轮胎车按汽车模型（不原地转）
			PILOTS.put(shipId, p);
            if(front)frontOrders.add(shipId);
		}
		p.roadBase = travel ? speed : Double.NaN;
		p.trip = travel ? new com.yourname.radaraddon.ai.ground.nav.GroundRoadTrip(x,z) : null;
		SPEED.put(shipId, travel ? Double.NaN : speed);
		MODE.remove(shipId);
		p.goTo(x, z);
		GroundNavLink.replanned(shipId);
		return null;
	}

    public static boolean recoverFront(long shipId, double x, double z) {
        GroundNavPilot p = PILOTS.get(shipId);
        if (p == null || !frontOrders.contains(shipId) || p.goalX != x || p.goalZ != z || GroundNavLink.driverBusy(shipId)
                || !p.recoverFront()) return false;
        GroundNavLink.replanned(shipId);
        return true;
    }

	/** Traffic waits never count towards the convoy's 30s terrain-stall timer. */
	public static boolean convoyYielding(long shipId) {
		GroundNavPilot p = PILOTS.get(shipId);
		return p != null && p.model == GroundModel.TRUCK && p.trip != null
				&& (p.local.blocked && !p.local.staticBlocked || "yield".equals(p.intent.why));
	}

	/** Only the convoy director may request an early, traffic-aware reverse. */
	public static boolean recoverConvoy(long shipId, double x, double z) {
		GroundNavPilot p = PILOTS.get(shipId);
		if (p == null || GroundNavLink.driverBusy(shipId) || !p.recoverConvoy(x,z)) return false;
		MODE.remove(shipId);
		GroundNavLink.replanned(shipId);
		return true;
	}

	/** Drops the routed drive (the caller stops the vehicle). */
	public static void stop(long shipId) {
        com.yourname.radaraddon.campaign.CampaignConstruction.forget(shipId);
		frontOrders.remove(shipId);
        GroundNavPilot p = PILOTS.remove(shipId);
		if (p != null && reservations != null) reservations.release(p.id);
		SPEED.remove(shipId);
		ROUTE.remove(shipId);
		MODE.remove(shipId);
	}

	/** A partial endpoint cannot advance without a new request. Normal arrival still uses the driver. */
	public static boolean needsRetry(long shipId) {
		GroundNavPilot p = PILOTS.get(shipId);
		return p != null && p.trip == null && (p.failed() || (p.arrived() && p.partial));
	}

	public static boolean frontOrder(long shipId) {
		GroundNavPilot p=PILOTS.get(shipId);
		return p!=null && frontOrders.contains(shipId);
	}

	public static boolean active(long shipId) {
		return PILOTS.containsKey(shipId);
	}

	/** One line for {@code /radar_ai ground status}; null = no routed drive. */
	public static String describe(long shipId) {
		GroundNavPilot p = PILOTS.get(shipId);
		if (p == null) return null;
		GroundRoute r = p.route();
		return String.format(java.util.Locale.ROOT, "寻路：%s → (%.1f, %.1f)%s，重规划 %d 次，卡住 %d 次%s", modeName(p.mode), p.goalX, p.goalZ,
				r == null ? "" : String.format(java.util.Locale.ROOT, "，路线 %d 点 %.0f m", r.n(), r.length()), p.replans, p.stuckEventsTotal, p.lastEvent.isEmpty() ? "" : "，最近：" + p.lastEvent);
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || PILOTS.isEmpty() || world == null) {
			return;
		}
		budget.beginTick();
		long now = world.getGameTime();
		for (Iterator<Map.Entry<Long, GroundNavPilot>> it = PILOTS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, GroundNavPilot> e = it.next();
			long sid = e.getKey();
			GroundNavPilot p = e.getValue();
			if (com.yourname.radaraddon.campaign.CampaignGroundTanks.byShip(sid) != null || GroundTacTest.owns(sid) || GroundPilots.pilot(sid) == null) {
				// the campaign / a GV-11 test tank's AI drives it now, or its core is gone
				reservations.release(p.id);
				SPEED.remove(sid);
				ROUTE.remove(sid);
				MODE.remove(sid);
				frontOrders.remove(sid);
                it.remove();
				continue;
			}
			if (!GroundNavLink.feed(sid, STATE)) {
				continue;
			}
            if (!p.arrived() && GroundPilots.modelOf(sid) == GroundModel.TRUCK)
                com.yourname.radaraddon.campaign.CampaignConstruction.focus(world,sid,STATE.x,STATE.z,p.goalX,p.goalZ);
            else com.yourname.radaraddon.campaign.CampaignConstruction.forget(sid);
			boolean busy=GroundNavLink.driverBusy(sid);
			if (busy) p.follower.touchProgress(budget.tick);
			if (p.trip!=null && p.trip.update(p,STATE,now,busy)) {
				GroundNavLink.replanned(sid);
				RadarAddonMod.LOGGER.info("[GV-9] travel {} replan at ({}, {}) via ({}, {}) to ({}, {})",sid,
						Math.round(STATE.x),Math.round(STATE.z),Math.round(p.goalX),Math.round(p.goalZ),Math.round(p.trip.x),Math.round(p.trip.z));
			}
			com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in = p.tick(STATE, NONE, 0, budget);
			GroundNavBridge.cap(in, SPEED.getOrDefault(sid, Double.NaN));
			GroundRoute r = p.route();
			if (r != ROUTE.get(sid)) {
				ROUTE.put(sid, r);
				GroundNavLink.replanned(sid);
			}
			GroundNavLink.post(sid, in, STATE, p.arrived(), now);
			Integer was = MODE.put(sid, p.mode);
			if (was == null || was != p.mode) {
				RadarAddonMod.LOGGER.info("[GV-9] goto ship {}: {} → ({}, {}){}", sid, modeName(p.mode), Math.round(p.goalX), Math.round(p.goalZ),
						p.lastEvent.isEmpty() ? "" : " (" + p.lastEvent + ")");
			}
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		PILOTS.clear();
		SPEED.clear();
		ROUTE.clear();
		MODE.clear();
		world = null;
		map = null; tracks.clear(); spans.clear(); frontOrders.clear();
		reservations = null;
		budget = null;
	}

	private static boolean ensureWorld(ServerLevel level) {
		if (world == level && map != null) {
			return true;
		}
		GroundTerrainLevel terrain = GroundTerrainLevel.of(level);
		if (terrain == null) {
			return false;
		}
		PILOTS.clear();
		SPEED.clear();
		ROUTE.clear();
		MODE.clear();
		world = level;
		tracks.clear(); spans.clear(); frontOrders.clear();
		map = new GroundNavMap(terrain, new GroundNavRules(GroundModel.T72));
		reservations = new GroundReservations(MAX);
		budget = new GroundNavBudget();
		budget.nanosPerTick = NANOS_PER_TICK;
		return true;
	}

	private static int freeSlot() {
		for (int i = 0; i < MAX; i++) {
			boolean used = false;
			for (GroundNavPilot p : PILOTS.values()) {
				if (p.id == i) {
					used = true;
					break;
				}
			}
			if (!used) return i;
		}
		return -1;
	}

	static String modeName(int mode) {
		return switch (mode) {
			case GroundNavPilot.PLANNING -> "规划中";
			case GroundNavPilot.FOLLOWING -> "沿路线开";
			case GroundNavPilot.SEEKING -> "追站位";
			case GroundNavPilot.ARRIVED -> "到达";
			case GroundNavPilot.FAILED -> "找不到路";
			default -> "待命";
		};
	}
}
