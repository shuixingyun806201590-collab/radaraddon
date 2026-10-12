package com.yourname.radaraddon.network;

import com.yourname.radaraddon.wingman.DroneStationBlockEntity;
import com.yourname.radaraddon.wingman.DroneStationMenu;
import com.yourname.radaraddon.wingman.WingmanBehaviorKind;
import com.yourname.radaraddon.wingman.WingmanFormation;
import com.yourname.radaraddon.wingman.WingmanMode;
import com.yourname.radaraddon.wingman.WingmanStripSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public class DroneStationSyncPacket {
	public final BlockPos pos;
	public final boolean bound;
	public final UUID wingman;
	public final int modeOrd;
	public final String status;
	public final int selected;
	public final List<UUID> wingmen;
	public final int behaviorOrd;
	public final boolean fireAsk;
	public final int selectedEntityId;
	public final List<WingmanStripSnap> strips;
	public final boolean hasGps;
	public final double gpsX;
	public final double gpsY;
	public final double gpsZ;
	public final int iffCode;
	public final int profileOrd;
	public final double cruiseAlt;
	public final int selectedMask;

	public DroneStationSyncPacket(BlockPos pos, boolean bound, UUID wingman, int modeOrd, String status) {
		this(pos, bound, wingman, modeOrd, status, 0, List.of(), 0, false, 0, emptyStrips(), false, 0, 0, 0, 0, 0, Double.NaN, 1);
	}

	public DroneStationSyncPacket(BlockPos pos, boolean bound, UUID wingman, int modeOrd, String status,
								  int selected, List<UUID> wingmen, int behaviorOrd, boolean fireAsk,
								  int selectedEntityId) {
		this(pos, bound, wingman, modeOrd, status, selected, wingmen, behaviorOrd, fireAsk, selectedEntityId,
				emptyStrips(), false, 0, 0, 0, 0, 0, Double.NaN, 1 << Math.max(0, selected));
	}

	public DroneStationSyncPacket(BlockPos pos, boolean bound, UUID wingman, int modeOrd, String status,
								  int selected, List<UUID> wingmen, int behaviorOrd, boolean fireAsk,
								  int selectedEntityId, List<WingmanStripSnap> strips) {
		this(pos, bound, wingman, modeOrd, status, selected, wingmen, behaviorOrd, fireAsk, selectedEntityId,
				strips, false, 0, 0, 0, 0, 0, Double.NaN, 1 << Math.max(0, selected));
	}

	public DroneStationSyncPacket(BlockPos pos, boolean bound, UUID wingman, int modeOrd, String status,
								  int selected, List<UUID> wingmen, int behaviorOrd, boolean fireAsk,
								  int selectedEntityId, List<WingmanStripSnap> strips, boolean hasGps,
								  double gpsX, double gpsY, double gpsZ) {
		this(pos, bound, wingman, modeOrd, status, selected, wingmen, behaviorOrd, fireAsk, selectedEntityId,
				strips, hasGps, gpsX, gpsY, gpsZ, 0, 0, Double.NaN, 1 << Math.max(0, selected));
	}

	public DroneStationSyncPacket(BlockPos pos, boolean bound, UUID wingman, int modeOrd, String status,
								  int selected, List<UUID> wingmen, int behaviorOrd, boolean fireAsk,
								  int selectedEntityId, List<WingmanStripSnap> strips, boolean hasGps,
								  double gpsX, double gpsY, double gpsZ, int iffCode, int profileOrd, double cruiseAlt) {
		this(pos, bound, wingman, modeOrd, status, selected, wingmen, behaviorOrd, fireAsk, selectedEntityId,
				strips, hasGps, gpsX, gpsY, gpsZ, iffCode, profileOrd, cruiseAlt, 1 << Math.max(0, selected));
	}

	public DroneStationSyncPacket(BlockPos pos, boolean bound, UUID wingman, int modeOrd, String status,
								  int selected, List<UUID> wingmen, int behaviorOrd, boolean fireAsk,
								  int selectedEntityId, List<WingmanStripSnap> strips, boolean hasGps,
								  double gpsX, double gpsY, double gpsZ, int iffCode, int profileOrd, double cruiseAlt,
								  int selectedMask) {
		this.pos = pos;
		this.bound = bound;
		this.wingman = wingman;
		this.modeOrd = modeOrd;
		this.status = status == null ? "" : (status.length() > 64 ? status.substring(0, 64) : status);
		this.selected = selected;
		this.wingmen = wingmen == null ? List.of() : List.copyOf(wingmen);
		this.behaviorOrd = behaviorOrd;
		this.fireAsk = fireAsk;
		this.selectedEntityId = selectedEntityId;
		this.strips = padStrips(strips);
		this.hasGps = hasGps;
		this.gpsX = gpsX;
		this.gpsY = gpsY;
		this.gpsZ = gpsZ;
		this.iffCode = iffCode;
		this.profileOrd = profileOrd;
		this.cruiseAlt = cruiseAlt;
		this.selectedMask = selectedMask;
	}

	public static DroneStationSyncPacket from(DroneStationBlockEntity be) {
		boolean bound = be.getBoundWingman() != null;
		String beh = WingmanBehaviorKind.byOrdinal(be.behaviorOrd()).labelZh();
		String st;
		if (!bound) {
			st = "NO WINGMAN";
		} else {
			st = "BOUND " + be.boundCount() + "  " + be.mode().labelZh()
					+ (beh.isEmpty() ? "" : " · " + beh)
					+ (be.fireAsk() ? "  待确认开火" : "");
		}
		int eid = 0;
		List<WingmanStripSnap> strips = emptyStrips();
		com.yourname.radaraddon.wingman.LoyalWingmanEntity liveWm = null;
		if (be.getLevel() instanceof net.minecraft.server.level.ServerLevel sl) {
			var wm = com.yourname.radaraddon.wingman.DroneStationIndex.findWingman(sl, be);
			liveWm = wm;
			if (wm != null) eid = wm.getId();
			List<UUID> ids = be.boundAll();
			List<com.yourname.radaraddon.wingman.LoyalWingmanEntity> liveAll =
					com.yourname.radaraddon.wingman.DroneStationIndex.findAll(sl, be);
			for (int i = 0; i < WingmanFormation.MAX_SLOTS; i++) {
				WingmanStripSnap snap = WingmanStripSnap.EMPTY;
				if (i < ids.size()) {
					UUID id = ids.get(i);
					for (var live : liveAll) {
						if (live != null && id.equals(live.getUUID())) {
							snap = WingmanStripSnap.of(live);
							break;
						}
					}
					if (snap.phase == WingmanStripSnap.PHASE_EMPTY) {
						net.minecraft.world.phys.Vec3 last = be.lastWorldOf(id);
						snap = WingmanStripSnap.lost(
								last == null ? 0f : (float) last.x,
								last == null ? 0f : (float) last.z);
					}
				}
				strips.set(i, snap);
			}
			BlockPos station = be.getBlockPos();
			boolean yard = Math.abs(station.getX()) > 8_000_000 || Math.abs(station.getZ()) > 8_000_000;
			if (!yard) {
				List<com.yourname.radaraddon.wingman.LoyalWingmanScanResult> decks =
						com.yourname.radaraddon.wingman.WingmanDeckScan.near(sl, station);
				int di = 0;
				for (int i = 0; i < WingmanFormation.MAX_SLOTS && di < decks.size(); i++) {
					if (strips.get(i).phase != WingmanStripSnap.PHASE_EMPTY) continue;
					var c = com.yourname.radaraddon.wingman.WingmanDeckScan.centerOf(decks.get(di++));
					strips.set(i, WingmanStripSnap.onDeck((float) c.x, (float) c.z));
				}
			}
		}
		if (liveWm != null && liveWm.getMode() == WingmanMode.RTB
				&& liveWm.approach != null && liveWm.approach != com.yourname.radaraddon.wingman.WingmanApproachPhase.NONE) {
			st = st + "  " + liveWm.approach.name();
		}
		var gps = be.gpsAim();
		int profile = 0;
		double alt = Double.NaN;
		if (liveWm != null) {
			profile = liveWm.podProfile().ordinal();
			alt = liveWm.cruiseAltOr(liveWm.getY());
		}
		return new DroneStationSyncPacket(be.getBlockPos(), bound, be.getBoundWingman(),
				be.mode().ordinal(), st, be.selectedIndex(), be.boundAll(),
				be.behaviorOrd(), be.fireAsk(), eid, strips, be.hasGps(),
				gps == null ? 0 : gps.x, gps == null ? 0 : gps.y, gps == null ? 0 : gps.z,
				be.getIffCode(), profile, alt, be.selectedMask());
	}

	public static void encode(DroneStationSyncPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeBoolean(pkt.bound);
		buf.writeBoolean(pkt.wingman != null);
		if (pkt.wingman != null) buf.writeUUID(pkt.wingman);
		buf.writeVarInt(pkt.modeOrd);
		buf.writeUtf(pkt.status, 64);
		buf.writeVarInt(pkt.selected);
		buf.writeVarInt(pkt.wingmen.size());
		for (UUID id : pkt.wingmen) buf.writeUUID(id);
		buf.writeVarInt(pkt.behaviorOrd);
		buf.writeBoolean(pkt.fireAsk);
		buf.writeVarInt(pkt.selectedEntityId);
		for (int i = 0; i < WingmanFormation.MAX_SLOTS; i++) {
			WingmanStripSnap.write(buf, i < pkt.strips.size() ? pkt.strips.get(i) : WingmanStripSnap.EMPTY);
		}
		buf.writeBoolean(pkt.hasGps);
		buf.writeDouble(pkt.gpsX);
		buf.writeDouble(pkt.gpsY);
		buf.writeDouble(pkt.gpsZ);
		buf.writeVarInt(pkt.iffCode);
		buf.writeVarInt(pkt.profileOrd);
		buf.writeDouble(pkt.cruiseAlt);
		buf.writeVarInt(pkt.selectedMask);
	}

	public static DroneStationSyncPacket decode(FriendlyByteBuf buf) {
		BlockPos pos = buf.readBlockPos();
		boolean bound = buf.readBoolean();
		UUID id = buf.readBoolean() ? buf.readUUID() : null;
		int mode = buf.readVarInt();
		String status = buf.readUtf(64);
		int selected = buf.readVarInt();
		int n = buf.readVarInt();
		List<UUID> list = new ArrayList<>(n);
		for (int i = 0; i < n; i++) list.add(buf.readUUID());
		int beh = buf.readVarInt();
		boolean ask = buf.readBoolean();
		int eid = buf.readVarInt();
		List<WingmanStripSnap> strips = new ArrayList<>(WingmanFormation.MAX_SLOTS);
		for (int i = 0; i < WingmanFormation.MAX_SLOTS; i++) {
			strips.add(WingmanStripSnap.read(buf));
		}
		boolean hasGps = buf.readBoolean();
		double gx = buf.readDouble();
		double gy = buf.readDouble();
		double gz = buf.readDouble();
		int iff = buf.readVarInt();
		int profile = buf.readVarInt();
		double alt = buf.readDouble();
		int mask = buf.readVarInt();
		return new DroneStationSyncPacket(pos, bound, id, mode, status, selected, list, beh, ask, eid, strips,
				hasGps, gx, gy, gz, iff, profile, alt, mask);
	}

	public static void handle(DroneStationSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run("droneStationSync", DroneStationSyncPacket.class, pkt));
		ctx.get().setPacketHandled(true);
	}

	public static void applyClient(DroneStationSyncPacket pkt) {
		com.yourname.radaraddon.client.WingmanHudClient.accept(pkt);
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && mc.player.containerMenu instanceof DroneStationMenu m
				&& pkt.pos.equals(m.getBlockPos())) {
			m.bound = pkt.bound;
			m.mode = WingmanMode.byOrdinal(pkt.modeOrd);
			m.status = pkt.status;
			m.selected = pkt.selected;
			m.boundCount = pkt.wingmen.size();
			m.fireAsk = pkt.fireAsk;
			m.behaviorOrd = pkt.behaviorOrd;
			m.strips = pkt.strips;
			m.hasGps = pkt.hasGps;
			m.gpsX = pkt.gpsX;
			m.gpsY = pkt.gpsY;
			m.gpsZ = pkt.gpsZ;
			m.iffCode = pkt.iffCode;
			m.profileOrd = pkt.profileOrd;
			m.cruiseAlt = pkt.cruiseAlt;
			m.selectedMask = pkt.selectedMask;
		}
	}

	private static List<WingmanStripSnap> emptyStrips() {
		List<WingmanStripSnap> list = new ArrayList<>(WingmanFormation.MAX_SLOTS);
		for (int i = 0; i < WingmanFormation.MAX_SLOTS; i++) list.add(WingmanStripSnap.EMPTY);
		return list;
	}

	private static List<WingmanStripSnap> padStrips(List<WingmanStripSnap> in) {
		List<WingmanStripSnap> list = emptyStrips();
		if (in == null) return list;
		for (int i = 0; i < Math.min(WingmanFormation.MAX_SLOTS, in.size()); i++) {
			list.set(i, in.get(i) != null ? in.get(i) : WingmanStripSnap.EMPTY);
		}
		return list;
	}
}
