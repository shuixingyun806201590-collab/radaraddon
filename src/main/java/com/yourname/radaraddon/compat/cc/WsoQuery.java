package com.yourname.radaraddon.compat.cc;

import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.block.entity.AirborneMissileTrack;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.display.ShipSensorScan;
import com.yourname.radaraddon.display.ShipSensorScanResult;
import com.yourname.radaraddon.firecontrol.FireControlTarget;
import com.yourname.radaraddon.firecontrol.FireControlTrack;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.munition.MunitionLoadHud;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 控制学 / CC 共用的本船武器官查询。无 CC、无 LuaJ 类型。
 * 只读已加载 chunk 里已有 BE，不 {@code Level#getBlockEntity}。
 */
public final class WsoQuery {

	public static final double OPERATOR_RANGE = 64.0;
	private static final int WRITE_COOLDOWN = 8;

	private static final ConcurrentHashMap<Long, Long> LAST_WRITE = new ConcurrentHashMap<>();

	private final Level level;
	private final BlockPos anchor;

	private WsoQuery(Level level, BlockPos anchor) {
		this.level = level;
		this.anchor = anchor.immutable();
	}

	@Nullable
	public static WsoQuery of(@Nullable Level level, @Nullable BlockPos anchor) {
		if (level == null || anchor == null) return null;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		if (level.isClientSide()) return null;
		return new WsoQuery(level, anchor);
	}

	public Object dispatch(String name, Object[] args) {
		if (name == null) return err("no method");
		return switch (name) {
			case "snapshot" -> snapshot();
			case "getOwnShipId" -> getOwnShipId();
			case "listSensors" -> listSensors();
			case "getSearchContacts" -> getSearchContacts();
			case "getTrackStatus" -> getTrackStatus();
			case "getLockTarget" -> getLockTarget();
			case "getLockedPos" -> getLockedPos();
			case "getAirborneStatus" -> getAirborneStatus();
			case "getStores" -> getStores();
			case "getSelectedStore" -> getSelectedStore();
			case "getGps" -> getGps();
			case "getDesignation" -> getDesignation();
			case "selectStore" -> selectStore(intArg(args, 0));
			case "lock" -> lock(longArg(args, 0));
			case "unlock" -> unlock();
			case "setGps" -> setGps(doubleArg(args, 0), doubleArg(args, 1), doubleArg(args, 2));
			case "clearGps" -> clearGps();
			case "fire" -> fire(-1);
			case "fireStore" -> fire(intArg(args, 0));
			default -> err("unknown " + name);
		};
	}

	public Map<String, Object> snapshot() {
		Map<String, Object> m = map();
		m.put("shipId", getOwnShipId());
		m.put("sensors", listSensors());
		m.put("search", getSearchContacts());
		m.put("track", getTrackStatus());
		m.put("airborne", getAirborneStatus());
		m.put("stores", getStores());
		m.put("selected", getSelectedStore());
		m.put("gps", getGps());
		m.put("designation", getDesignation());
		return m;
	}

	public long getOwnShipId() {
		return ScanContext.ownShipId(level, anchor);
	}

	public Map<String, Object> listSensors() {
		ShipSensorScanResult r = sensors();
		Map<String, Object> m = map();
		putPos(m, "search", r.search);
		putPos(m, "sonar", r.sonar);
		putPos(m, "tracking", r.tracking);
		putPos(m, "airborne", r.airborne);
		putPos(m, "fcr", r.fcr);
		putPos(m, "designator", r.designator);
		putPos(m, "laserPod", r.laserPod);
		m.put("searchN", r.searchN);
		m.put("trackingN", r.trackingN);
		m.put("airborneN", r.airborneN);
		m.put("fcrN", r.fcrN);
		m.put("laserPodN", r.laserPodN);
		m.put("designatorN", r.designatorN);
		return m;
	}

	public List<Map<String, Object>> getSearchContacts() {
		List<Map<String, Object>> out = new ArrayList<>();
		SearchRadarBlockEntity search = be(sensors().search, SearchRadarBlockEntity.class);
		if (search == null || !search.isPowered()) return out;
		Vec3 origin = Vec3.atCenterOf(search.getBlockPos());
		int i = 1;
		for (ShipScanResult s : search.getScanResults()) {
			if (s == null) continue;
			Map<String, Object> row = map();
			row.put("index", i++);
			row.put("shipId", s.shipId);
			putVec(row, "pos", s.center);
			putVec(row, "vel", s.velocity);
			row.put("range", s.distance);
			row.put("iffFriend", s.iffFriend);
			row.put("type", s.targetType);
			row.put("typeCode", s.typeCode());
			row.put("bearing", s.bearingFrom(origin));
			out.add(row);
		}
		return out;
	}

	public Map<String, Object> getTrackStatus() {
		Map<String, Object> m = map();
		TrackingRadarBlockEntity tr = trackingBe();
		if (tr == null) {
			m.put("present", false);
			return m;
		}
		m.put("present", true);
		m.put("powered", tr.isPowered());
		m.put("locked", tr.isLocked());
		m.put("lockedId", tr.getLockedShipId());
		m.put("queue", new ArrayList<>(tr.getTargetQueue()));
		RadarBand band = tr.getRadarBand();
		m.put("band", band != null ? band.code : "");
		m.put("mode", tr.getTrackMode() != null ? tr.getTrackMode().name() : "");
		GuidanceMode g = tr.getGuidanceMode();
		m.put("guidance", g != null ? g.name() : "");
		m.put("iff", tr.getIffCode());
		m.put("lockRange", tr.getLockRange());
		putTrackingLock(m, tr);
		return m;
	}

	/** 跟踪雷达当前锁：世界坐标/速度/方位，不必再拿 ID 去搜索雷达查。 */
	public Map<String, Object> getLockTarget() {
		Map<String, Object> m = map();
		TrackingRadarBlockEntity tr = trackingBe();
		if (tr == null) {
			m.put("ok", false);
			m.put("present", false);
			m.put("locked", false);
			return m;
		}
		m.put("ok", true);
		m.put("present", true);
		m.put("powered", tr.isPowered());
		m.put("locked", tr.isLocked());
		m.put("lockedId", tr.getLockedShipId());
		m.put("shipId", tr.getLockedShipId());
		putTrackingLock(m, tr);
		return m;
	}

	public Map<String, Object> getLockedPos() {
		return getLockTarget();
	}

	public Map<String, Object> getAirborneStatus() {
		Map<String, Object> m = map();
		AirborneRadarBlockEntity ar = airborneBe();
		if (ar == null) {
			m.put("present", false);
			return m;
		}
		m.put("present", true);
		m.put("powered", ar.isPowered());
		m.put("mode", ar.getMode() != null ? ar.getMode().name() : "");
		GuidanceMode g = ar.getGuidanceMode();
		m.put("guidance", g != null ? g.name() : "");
		m.put("iff", ar.getIffCode());
		m.put("locks", new ArrayList<>(ar.getLockedShipIds()));
		m.put("primaryLock", ar.getPrimaryLockedShipId());
		if (level instanceof ServerLevel sl && ar.getPrimaryLockedShipId() != 0L) {
			FireControlTarget.resolve(sl, ar.getPrimaryLockedShipId(), ar.getBlockPos())
					.ifPresent(t -> putLockKinematics(m, t, VsShipCache.getRadarWorldPos(sl, ar.getBlockPos())));
		}
		m.put("candidates", new ArrayList<>(ar.getCandidates()));
		List<Map<String, Object>> contacts = new ArrayList<>();
		int i = 1;
		for (AirborneRadarTarget t : ar.getSearchResults()) {
			if (t == null) continue;
			Map<String, Object> row = map();
			row.put("index", i++);
			row.put("shipId", t.shipId());
			putVec(row, "pos", t.pos());
			putVec(row, "vel", t.vel());
			row.put("range", t.distance());
			row.put("jammed", t.jammed());
			row.put("iffFriend", t.iffFriend());
			contacts.add(row);
		}
		m.put("contacts", contacts);
		List<Map<String, Object>> missiles = new ArrayList<>();
		for (AirborneMissileTrack mt : ar.getMissileTracks()) {
			if (mt == null) continue;
			Map<String, Object> row = map();
			row.put("id", mt.id() != null ? mt.id().toString() : "");
			putVec(row, "pos", mt.pos());
			putVec(row, "vel", mt.vel());
			row.put("range", mt.distance());
			missiles.add(row);
		}
		m.put("missiles", missiles);
		return m;
	}

	public List<Map<String, Object>> getStores() {
		List<Map<String, Object>> out = new ArrayList<>();
		BlockPos scanAt = storesAnchor();
		List<LaserPodRackScan.Slot> slots = LaserPodRackScan.scan(level, scanAt, LaserPodRackScan.FCR_MAX_SLOTS);
		int i = 1;
		for (LaserPodRackScan.Slot s : slots) {
			if (s == null) continue;
			MunitionLoadHud hud = MunitionLoad.hud(level, s.pos(), s.kind(), s.count());
			Map<String, Object> row = map();
			row.put("index", i++);
			putPos(row, "pos", s.pos());
			row.put("kind", s.kind() & 0xFF);
			row.put("name", s.label());
			row.put("count", s.count());
			row.put("loaded", s.loaded());
			row.put("ready", hud != null && hud.fireReady(s.kind(), s.loaded()));
			row.put("armingPct", hud != null ? (hud.armingPct() & 0xFF) : 0);
			row.put("fuelPct", hud != null ? (hud.fuelPct() & 0xFF) : 255);
			row.put("pg", LaserPodRackScan.isPgWeaponKind(s.kind()));
			row.put("dumb", LaserPodRackScan.isDumbBombKind(s.kind()));
			out.add(row);
		}
		return out;
	}

	public Map<String, Object> getSelectedStore() {
		Map<String, Object> m = map();
		LaserTargetingPodBlockEntity pod = be(sensors().laserPod, LaserTargetingPodBlockEntity.class);
		if (pod == null) {
			m.put("present", false);
			return m;
		}
		int slot = pod.getSelectedRackSlot();
		m.put("present", true);
		m.put("slot", slot + 1);
		m.put("lockedId", pod.getLockedShipId());
		m.put("lasing", pod.isLasing());
		putVec(m, "aim", pod.getAimPoint());
		return m;
	}

	public Map<String, Object> getGps() {
		Map<String, Object> m = map();
		AirborneFcrBlockEntity fcr = be(sensors().fcr, AirborneFcrBlockEntity.class);
		if (fcr == null) {
			m.put("present", false);
			return m;
		}
		m.put("present", true);
		m.put("powered", fcr.isPowered());
		m.put("hasGps", fcr.hasGps());
		m.put("shipId", fcr.gpsShipId());
		putVec(m, "aim", fcr.gpsAim());
		m.put("designatedId", fcr.getWsoDesignatedId());
		return m;
	}

	public Map<String, Object> getDesignation() {
		Map<String, Object> m = map();
		CoordinateDesignatorBlockEntity d = be(sensors().designator, CoordinateDesignatorBlockEntity.class);
		if (d == null) {
			m.put("present", false);
			return m;
		}
		m.put("present", true);
		m.put("powered", d.isPowered());
		m.put("shipId", d.getDesignatedShipId());
		m.put("manual", d.isManualTarget());
		putVec(m, "pos", d.getDesignatedPos());
		putVec(m, "manualPos", d.getManualTargetPos());
		m.put("heightOffset", d.getManualHeightOffset());
		return m;
	}

	public Map<String, Object> selectStore(int luaIndex) {
		Map<String, Object> gate = writeGate("selectStore");
		if (gate != null) return gate;
		LaserTargetingPodBlockEntity pod = be(sensors().laserPod, LaserTargetingPodBlockEntity.class);
		if (pod == null) return err("no laser pod");
		List<LaserPodRackScan.Slot> slots = LaserPodRackScan.scan(level, storesAnchor(), LaserPodRackScan.FCR_MAX_SLOTS);
		int idx = luaIndex - 1;
		if (idx < 0 || idx >= slots.size()) return err("bad store index");
		pod.setSelectedRackSlot(idx);
		return ok();
	}

	public Map<String, Object> lock(long shipId) {
		Map<String, Object> gate = writeGate("lock");
		if (gate != null) return gate;
		if (shipId == 0L) return err("shipId=0");
		if (!(level instanceof ServerLevel sl)) return err("not server");
		TrackingRadarBlockEntity tr = trackingBe();
		if (tr != null && tr.isPowered()) {
			tr.lock(shipId);
			return ok();
		}
		AirborneRadarBlockEntity ar = airborneBe();
		if (ar != null && ar.isPowered()) {
			ar.lock(shipId, sl);
			return ok();
		}
		return err("no powered tracker");
	}

	public Map<String, Object> unlock() {
		Map<String, Object> gate = writeGate("unlock");
		if (gate != null) return gate;
		if (!(level instanceof ServerLevel sl)) return err("not server");
		TrackingRadarBlockEntity tr = trackingBe();
		if (tr != null) tr.unlock();
		AirborneRadarBlockEntity ar = airborneBe();
		if (ar != null) ar.unlockAll(sl);
		return ok();
	}

	public Map<String, Object> setGps(double x, double y, double z) {
		Map<String, Object> gate = writeGate("setGps");
		if (gate != null) return gate;
		if (!NetworkGuards.isFiniteVec(x, y, z)) return err("bad coords");
		AirborneFcrBlockEntity fcr = be(sensors().fcr, AirborneFcrBlockEntity.class);
		if (fcr == null) return err("no FCR");
		fcr.setGpsPoint(new Vec3(x, y, z), 0L);
		return ok();
	}

	public Map<String, Object> clearGps() {
		Map<String, Object> gate = writeGate("clearGps");
		if (gate != null) return gate;
		AirborneFcrBlockEntity fcr = be(sensors().fcr, AirborneFcrBlockEntity.class);
		if (fcr == null) return err("no FCR");
		fcr.clearGps();
		return ok();
	}

	public Map<String, Object> fire(int luaIndex) {
		Map<String, Object> gate = writeGate("fire");
		if (gate != null) return gate;
		if (!(level instanceof ServerLevel sl)) return err("not server");
		ServerPlayer op = operator();
		if (op == null) return err("no operator nearby");
		LaserTargetingPodBlockEntity pod = be(sensors().laserPod, LaserTargetingPodBlockEntity.class);
		if (luaIndex > 0) {
			List<LaserPodRackScan.Slot> slots = LaserPodRackScan.scan(sl, storesAnchor(), LaserPodRackScan.FCR_MAX_SLOTS);
			int idx = luaIndex - 1;
			if (idx < 0 || idx >= slots.size()) return err("bad store index");
			if (pod != null) pod.setSelectedRackSlot(idx);
			LaserPodRackScan.Slot slot = slots.get(idx);
			String deny = MunitionLoad.denyReason(sl, slot.pos(), slot);
			if (deny != null) return err(strip(deny));
			boolean okFire = LaserPodRackScan.fire(sl, slot.pos());
			return okFire ? ok() : err("fire failed");
		}
		if (pod != null) {
			String msg = pod.tryFireSelectedRack(op);
			return fireMsg(msg);
		}
		List<LaserPodRackScan.Slot> slots = LaserPodRackScan.scan(sl, storesAnchor(), LaserPodRackScan.FCR_MAX_SLOTS);
		if (slots.isEmpty()) return err("no stores");
		LaserPodRackScan.Slot slot = slots.get(0);
		String deny = MunitionLoad.denyReason(sl, slot.pos(), slot);
		if (deny != null) return err(strip(deny));
		return LaserPodRackScan.fire(sl, slot.pos()) ? ok() : err("fire failed");
	}

	@Nullable
	private Map<String, Object> writeGate(String op) {
		if (!(level instanceof ServerLevel sl)) return err("not server");
		if (operator() == null) return err("no operator nearby");
		long now = sl.getGameTime();
		long key = anchor.asLong() ^ ((long) op.hashCode() << 32);
		Long prev = LAST_WRITE.put(key, now);
		if (prev != null && now - prev < WRITE_COOLDOWN) return err("cooldown");
		return null;
	}

	@Nullable
	private ServerPlayer operator() {
		if (!(level instanceof ServerLevel sl)) return null;
		for (ServerPlayer p : sl.players()) {
			if (NetworkGuards.requireNearBlock(p, anchor, OPERATOR_RANGE)) return p;
		}
		return null;
	}

	private TrackingRadarBlockEntity trackingBe() {
		TrackingRadarBlockEntity self = be(anchor, TrackingRadarBlockEntity.class);
		if (self != null) return self;
		return be(sensors().tracking, TrackingRadarBlockEntity.class);
	}

	private AirborneRadarBlockEntity airborneBe() {
		AirborneRadarBlockEntity self = be(anchor, AirborneRadarBlockEntity.class);
		if (self != null) return self;
		return be(sensors().airborne, AirborneRadarBlockEntity.class);
	}

	private ShipSensorScanResult sensors() {
		return ShipSensorScan.scan(level, anchor);
	}

	private BlockPos storesAnchor() {
		ShipSensorScanResult r = sensors();
		if (r.laserPod != null) return r.laserPod;
		if (r.fcr != null) return r.fcr;
		if (r.airborne != null) return r.airborne;
		if (r.tracking != null) return r.tracking;
		return anchor;
	}

	@Nullable
	private <T extends BlockEntity> T be(@Nullable BlockPos pos, Class<T> type) {
		BlockEntity found = existingBe(pos);
		return type.isInstance(found) ? type.cast(found) : null;
	}

	@Nullable
	private BlockEntity existingBe(@Nullable BlockPos pos) {
		if (pos == null || level == null) return null;
		if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return null;
		LevelChunk chunk = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
		return chunk.getBlockEntities().get(pos);
	}

	private static Map<String, Object> map() {
		return new LinkedHashMap<>();
	}

	private static Map<String, Object> ok() {
		Map<String, Object> m = map();
		m.put("ok", true);
		return m;
	}

	private static Map<String, Object> fireMsg(@Nullable String msg) {
		if (msg != null && (msg.startsWith("§c") || msg.startsWith("§e") || msg.startsWith("§7"))) {
			return err(strip(msg));
		}
		Map<String, Object> m = ok();
		if (msg != null && !msg.isEmpty()) m.put("msg", strip(msg));
		return m;
	}

	private static Map<String, Object> err(String msg) {
		Map<String, Object> m = map();
		m.put("ok", false);
		m.put("error", msg != null ? msg : "error");
		return m;
	}

	private void putTrackingLock(Map<String, Object> m, TrackingRadarBlockEntity tr) {
		if (!(level instanceof ServerLevel sl) || tr == null || !tr.isLocked()) {
			m.put("hasPos", false);
			return;
		}
		FireControlTarget.fromRadar(sl, tr.getBlockPos()).ifPresentOrElse(
				t -> putLockKinematics(m, t, VsShipCache.getRadarWorldPos(sl, tr.getBlockPos())),
				() -> m.put("hasPos", false));
	}

	private static void putLockKinematics(Map<String, Object> m, FireControlTrack t, Vec3 radarWorld) {
		if (t == null || t.pos() == null) {
			m.put("hasPos", false);
			return;
		}
		Vec3 p = t.pos();
		Vec3 v = t.vel() != null ? t.vel() : Vec3.ZERO;
		m.put("hasPos", true);
		m.put("shipId", t.id());
		m.put("x", p.x);
		m.put("y", p.y);
		m.put("z", p.z);
		m.put("vx", v.x);
		m.put("vy", v.y);
		m.put("vz", v.z);
		putVec(m, "pos", p);
		putVec(m, "vel", v);
		m.put("dx", t.dx());
		m.put("dy", t.dy());
		m.put("dz", t.dz());
		if (radarWorld != null) {
			double range = p.distanceTo(radarWorld);
			m.put("range", range);
			double brg = Math.toDegrees(Math.atan2(p.z - radarWorld.z, p.x - radarWorld.x));
			if (brg < 0) brg += 360;
			m.put("bearing", brg);
			double horiz = Math.hypot(p.x - radarWorld.x, p.z - radarWorld.z);
			m.put("elevation", Math.toDegrees(Math.atan2(p.y - radarWorld.y, horiz)));
			putVec(m, "radarWorld", radarWorld);
		}
	}

	private static void putPos(Map<String, Object> m, String key, @Nullable BlockPos p) {
		if (p == null) {
			m.put(key, null);
			return;
		}
		Map<String, Object> row = map();
		row.put("x", p.getX());
		row.put("y", p.getY());
		row.put("z", p.getZ());
		m.put(key, row);
	}

	private static void putVec(Map<String, Object> m, String key, @Nullable Vec3 v) {
		if (v == null) {
			m.put(key, null);
			return;
		}
		Map<String, Object> row = map();
		row.put("x", v.x);
		row.put("y", v.y);
		row.put("z", v.z);
		m.put(key, row);
	}

	private static int intArg(Object[] args, int i) {
		if (args == null || i >= args.length || args[i] == null) return 0;
		if (args[i] instanceof Number n) return n.intValue();
		try {
			return (int) Double.parseDouble(String.valueOf(args[i]));
		} catch (Exception e) {
			return 0;
		}
	}

	private static long longArg(Object[] args, int i) {
		if (args == null || i >= args.length || args[i] == null) return 0L;
		if (args[i] instanceof Number n) return n.longValue();
		try {
			return (long) Double.parseDouble(String.valueOf(args[i]));
		} catch (Exception e) {
			return 0L;
		}
	}

	private static double doubleArg(Object[] args, int i) {
		if (args == null || i >= args.length || args[i] == null) return 0.0;
		if (args[i] instanceof Number n) return n.doubleValue();
		try {
			return Double.parseDouble(String.valueOf(args[i]));
		} catch (Exception e) {
			return 0.0;
		}
	}

	private static String strip(String s) {
		if (s == null) return "";
		return s.replaceAll("§.", "");
	}
}
