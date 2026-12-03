package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.menu.AirborneFcrMenu;
import com.yourname.radaraddon.network.DroneStationSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class DroneStationBlockEntity extends BlockEntity {

	private final List<UUID> bound = new ArrayList<>();
	private int selected;
	private int selectedMask = 1;
	private WingmanMode mode = WingmanMode.HOLD;
	private Vec3 gps = Vec3.ZERO;
	private boolean hasGps;
	private long gpsShipId;
	private long lockShipId;
	private boolean fireAsk;
	private int behaviorOrd;
	private int tick;
	private int iffCode;
	private final Map<UUID, Vec3> lastWorld = new LinkedHashMap<>();

	public DroneStationBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.DRONE_STATION_BE.get(), pos, state);
	}

	public void serverTick() {
		if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		try {
			serverTickInner(sl);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[DroneStation] tick {} {}", worldPosition, t.toString());
		}
	}

	private void serverTickInner(ServerLevel sl) {
		tick++;
		if ((tick & 15) == 0) {
			WingmanRackIndex.noteStation(sl, worldPosition);
		}
		if (!bound.isEmpty()) {
			DroneStationIndex.rememberAll(worldPosition, bound);
		}
		if (tick <= 5 || tick % 10 == 0) {
			WingmanGpsTickets.pulse(sl, this);
		}
		if (tick > 5 && tick % 10 != 0) return;
		LoyalWingmanEntity wm = DroneStationIndex.findWingman(sl, this);
		if (wm != null) {
			this.mode = wm.getMode();
			this.behaviorOrd = wm.behavior.ordinal();
			this.fireAsk = wm.fireAsk;
			wm.stationIff = this.iffCode;
		}
		boolean wroteStationGps = false;
		for (LoyalWingmanEntity live : DroneStationIndex.findAll(sl, this)) {
			live.stationIff = this.iffCode;
			if (live.lockShipId == 0L && lockShipId != 0L && gpsShipId != 0L) {
				live.lockShipId = lockShipId;
			}
			long track = live.lockShipId != 0L ? live.lockShipId : lockShipId;
			if (gpsShipId != 0L) track = gpsShipId;
			boolean chase = gpsShipId != 0L && track == gpsShipId
					&& live.podProfile() != WingmanPodProfile.LOYAL
					&& (live.getMode() == WingmanMode.GPS || live.getMode() == WingmanMode.ORBIT);
			Vec3 shipPos = chase ? WingmanSensorTick.navigationPosition(sl, live, track) : null;
			if (chase && shipPos != null) {
				Vec3 at = new Vec3(shipPos.x, live.cruiseAltOr(shipPos.y + 16.0), shipPos.z);
				if (!wroteStationGps) {
					setGps(at, gpsShipId);
					wroteStationGps = true;
				}
				live.setGps(at);
			} else if (!chase && hasGps && (live.getMode() == WingmanMode.GPS || live.getMode() == WingmanMode.ORBIT)) {
				Vec3 g = gpsAim();
				if (g != null && g.lengthSqr() > 1.0e-6) live.setGps(g);
			}
			noteLastWorld(live.getUUID(), live.position());
		}
		kickEoAtLoadEdge(sl);
		if (!hasViewer(sl)) return;
		var pkt = WingmanOps.buildFcrPacket(sl, this);
		var sync = DroneStationSyncPacket.from(this);
		for (ServerPlayer p : sl.players()) {
			if (p.containerMenu instanceof AirborneFcrMenu m && worldPosition.equals(m.getBlockPos())) {
				AirborneFcrBlockEntity.noteGpsOperator(p.getUUID(), worldPosition);
				if (WingmanPilotIndex.localPodOf(p.getUUID()) == null) {
					WingmanPilotIndex.openStation(p.getUUID(), worldPosition, getBoundWingman());
				}
				RadarAddonNetwork.sendToClient(p, pkt);
				RadarAddonNetwork.sendToClient(p, sync);
			}
			if (p.containerMenu instanceof DroneStationMenu dm && worldPosition.equals(dm.getBlockPos())) {
				RadarAddonNetwork.sendToClient(p, pkt);
				RadarAddonNetwork.sendToClient(p, sync);
			}
		}
	}

	private boolean hasViewer(ServerLevel sl) {
		for (ServerPlayer p : sl.players()) {
			if (p.containerMenu instanceof AirborneFcrMenu m && worldPosition.equals(m.getBlockPos())) {
				return true;
			}
			if (p.containerMenu instanceof DroneStationMenu dm && worldPosition.equals(dm.getBlockPos())) {
				return true;
			}
		}
		return false;
	}

	public void onOpen(ServerPlayer player) {
		if (player == null) return;
		if (WingmanPilotIndex.localPodOf(player.getUUID()) == null) {
			WingmanPilotIndex.openStation(player.getUUID(), worldPosition, getBoundWingman());
		}
		RadarAddonNetwork.sendToClient(player, DroneStationSyncPacket.from(this));
		if (level instanceof ServerLevel sl) {
			RadarAddonNetwork.sendToClient(player, WingmanOps.buildFcrPacket(sl, this));
		}
	}

	private void kickEoAtLoadEdge(ServerLevel sl) {
		int view = sl.getServer().getPlayerList().getViewDistance();
		for (ServerPlayer p : sl.players()) {
			if (!worldPosition.equals(WingmanPilotIndex.stationOf(p.getUUID()))) continue;
			if (WingmanPilotIndex.localPodOf(p.getUUID()) == null) continue;
			LoyalWingmanEntity live = WingmanOps.resolveWingman(sl, p, worldPosition);
			if (live == null) continue;
			if (!WingmanLoadEdge.atViewEdge(WingmanLoadEdge.worldOf(p), WingmanLoadEdge.worldOf(live), view)) {
				continue;
			}
			WingmanLaserBridge.clearUser(p, worldPosition);
			RadarAddonNetwork.sendToClient(p, new com.yourname.radaraddon.network.ExitLaserPodPacket(worldPosition));
			DroneStationBlock.openGui(p, worldPosition);
		}
	}

	@Nullable
	public Vec3 lastWorldOf(@Nullable UUID id) {
		return id == null ? null : lastWorld.get(id);
	}

	public void noteLastWorld(@Nullable UUID id, @Nullable Vec3 p) {
		if (id == null || p == null) return;
		if (!Double.isFinite(p.x) || !Double.isFinite(p.z)) return;
		Vec3 prev = lastWorld.get(id);
		if (!lastWorld.containsKey(id) && lastWorld.size() >= DroneStationIndex.MAX_SLOTS) {
			UUID first = lastWorld.keySet().iterator().next();
			lastWorld.remove(first);
		}
		lastWorld.put(id, p);
		if (prev != null
				&& (Mth.floor(prev.x) >> 4) == (Mth.floor(p.x) >> 4)
				&& (Mth.floor(prev.z) >> 4) == (Mth.floor(p.z) >> 4)
				&& Math.abs(prev.y - p.y) < 16.0) {
			return;
		}
		setChanged();
	}

	public void setBoundWingman(@Nullable UUID id) {
		if (id == null) return;
		addBoundWingman(id);
	}

	public void addBoundWingman(@Nullable UUID id) {
		if (id == null) return;
		if (!bound.contains(id) && bound.size() < DroneStationIndex.MAX_SLOTS) {
			bound.add(id);
		}
		if (bound.size() == 1) selected = 0;
		setChanged();
	}

	public void removeBound(@Nullable UUID id) {
		if (id == null) return;
		bound.remove(id);
		lastWorld.remove(id);
		if (selected >= bound.size()) selected = Math.max(0, bound.size() - 1);
		setChanged();
	}

	public void setSelected(int index) {
		selected = Mth.clamp(index, 0, WingmanFormation.MAX_SLOTS - 1);
		selectedMask = 1 << selected;
		setChanged();
	}

	public void setSelectedMask(int mask) {
		int bits = mask & ((1 << WingmanFormation.MAX_SLOTS) - 1);
		if (bits == 0) bits = 1 << Mth.clamp(selected, 0, WingmanFormation.MAX_SLOTS - 1);
		this.selectedMask = bits;
		this.selected = Integer.numberOfTrailingZeros(bits);
		setChanged();
	}

	public int selectedMask() {
		int bits = selectedMask & ((1 << WingmanFormation.MAX_SLOTS) - 1);
		if (bits == 0) return 1 << Mth.clamp(selected, 0, WingmanFormation.MAX_SLOTS - 1);
		return bits;
	}

	public int selectedIndex() {
		return selected;
	}

	public List<UUID> boundAll() {
		return List.copyOf(bound);
	}

	public int boundCount() {
		return bound.size();
	}

	@Nullable
	public UUID getBoundWingman() {
		if (bound.isEmpty()) return null;
		return bound.get(Mth.clamp(selected, 0, bound.size() - 1));
	}

	public WingmanMode mode() {
		return mode;
	}

	public void setMode(WingmanMode m) {
		this.mode = m == null ? WingmanMode.HOLD : m;
		setChanged();
	}

	public Vec3 gpsAim() {
		return gps;
	}

	public boolean hasGps() {
		return hasGps;
	}

	public long gpsShipId() {
		return gpsShipId;
	}

	public long lockShipId() {
		return lockShipId;
	}

	public void setLockShipId(long id) {
		this.lockShipId = id;
		setChanged();
	}

	public boolean fireAsk() {
		return fireAsk;
	}

	public void setFireAsk(boolean v) {
		this.fireAsk = v;
		setChanged();
	}

	public int behaviorOrd() {
		return behaviorOrd;
	}

	public void setBehaviorOrd(int v) {
		this.behaviorOrd = v;
		setChanged();
	}

	public int getIffCode() {
		return iffCode;
	}

	public void setIffCode(int code) {
		this.iffCode = com.yourname.radaraddon.IffRegistry.clamp(code);
		if (level instanceof ServerLevel sl) {
			for (LoyalWingmanEntity wm : DroneStationIndex.findAll(sl, worldPosition)) {
				wm.stationIff = this.iffCode;
				long cid = WingmanContactRegistry.idOf(wm.getUUID());
				com.yourname.radaraddon.IffRegistry.setTransient(sl, cid, this.iffCode);
			}
		}
		setChanged();
	}

	public void setGps(@Nullable Vec3 p, long shipId) {
		if (p == null && shipId == 0L) {
			this.hasGps = false;
			this.gps = Vec3.ZERO;
			this.gpsShipId = 0L;
		} else {
			this.hasGps = true;
			this.gps = p == null ? Vec3.ZERO : p;
			this.gpsShipId = shipId;
		}
		setChanged();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		ListTag list = new ListTag();
		for (UUID id : bound) {
			CompoundTag t = new CompoundTag();
			t.putUUID("Id", id);
			list.add(t);
		}
		tag.put("Wingmen", list);
		tag.putInt("Selected", selected);
		tag.putInt("SelectedMask", selectedMask());
		tag.putInt("Mode", mode.ordinal());
		tag.putBoolean("HasGps", hasGps);
		tag.putDouble("GpsX", gps.x);
		tag.putDouble("GpsY", gps.y);
		tag.putDouble("GpsZ", gps.z);
		tag.putLong("GpsShip", gpsShipId);
		tag.putLong("LockShip", lockShipId);
		tag.putBoolean("FireAsk", fireAsk);
		tag.putInt("Behavior", behaviorOrd);
		tag.putInt("IffCode", iffCode);
		if (!bound.isEmpty()) tag.putUUID("Wingman", bound.get(0));
		ListTag last = new ListTag();
		for (Map.Entry<UUID, Vec3> e : lastWorld.entrySet()) {
			if (e.getKey() == null || e.getValue() == null) continue;
			CompoundTag t = new CompoundTag();
			t.putUUID("Id", e.getKey());
			t.putDouble("X", e.getValue().x);
			t.putDouble("Y", e.getValue().y);
			t.putDouble("Z", e.getValue().z);
			last.add(t);
		}
		tag.put("LastWorld", last);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		bound.clear();
		if (tag.contains("Wingmen", Tag.TAG_LIST)) {
			ListTag list = tag.getList("Wingmen", Tag.TAG_COMPOUND);
			for (int i = 0; i < list.size(); i++) {
				CompoundTag t = list.getCompound(i);
				if (t.hasUUID("Id")) bound.add(t.getUUID("Id"));
			}
		}
		if (bound.isEmpty() && tag.hasUUID("Wingman")) {
			bound.add(tag.getUUID("Wingman"));
		}
		selected = tag.getInt("Selected");
		if (tag.contains("SelectedMask")) {
			selectedMask = tag.getInt("SelectedMask");
		} else {
			selectedMask = 1 << Mth.clamp(selected, 0, WingmanFormation.MAX_SLOTS - 1);
		}
		mode = WingmanMode.byOrdinal(tag.getInt("Mode"));
		hasGps = tag.getBoolean("HasGps");
		gps = new Vec3(tag.getDouble("GpsX"), tag.getDouble("GpsY"), tag.getDouble("GpsZ"));
		gpsShipId = tag.getLong("GpsShip");
		lockShipId = tag.getLong("LockShip");
		fireAsk = tag.getBoolean("FireAsk");
		behaviorOrd = tag.getInt("Behavior");
		iffCode = com.yourname.radaraddon.IffRegistry.clamp(tag.getInt("IffCode"));
		lastWorld.clear();
		if (tag.contains("LastWorld", Tag.TAG_LIST)) {
			ListTag list = tag.getList("LastWorld", Tag.TAG_COMPOUND);
			for (int i = 0; i < list.size() && lastWorld.size() < DroneStationIndex.MAX_SLOTS; i++) {
				CompoundTag t = list.getCompound(i);
				if (!t.hasUUID("Id")) continue;
				lastWorld.put(t.getUUID("Id"), new Vec3(t.getDouble("X"), t.getDouble("Y"), t.getDouble("Z")));
			}
		}
		DroneStationIndex.rememberAll(worldPosition, bound);
	}

	@Override
	public void setRemoved() {
		if (level instanceof ServerLevel sl) {
			WingmanGpsTickets.forget(sl, worldPosition);
		}
		DroneStationIndex.unbindStation(worldPosition);
		if (level instanceof ServerLevel sl) {
			WingmanRackIndex.forgetStation(sl, worldPosition);
		}
		super.setRemoved();
	}
}
