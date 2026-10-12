package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.DroneStationSyncPacket;
import net.minecraft.core.BlockPos;

/**
 * 僚机站台 HUD 客户端缓存。顶层类，禁止塞进 EventBus。
 */
public final class WingmanHudClient {

	public static BlockPos station = BlockPos.ZERO;
	public static boolean fireAsk;
	public static int selected;
	public static int boundCount;
	public static int behaviorOrd;
	public static int selectedEntityId;
	public static String status = "";
	public static boolean hasGps;
	public static double gpsX;
	public static double gpsY;
	public static double gpsZ;
	public static int iffCode;
	public static int profileOrd;
	public static double cruiseAlt;
	public static int selectedMask = 1;
	public static java.util.List<com.yourname.radaraddon.wingman.WingmanStripSnap> strips = java.util.List.of();

	private WingmanHudClient() {}

	public static void accept(DroneStationSyncPacket pkt) {
		if (pkt == null) return;
		station = pkt.pos;
		fireAsk = pkt.fireAsk;
		selected = pkt.selected;
		boundCount = pkt.wingmen == null ? 0 : pkt.wingmen.size();
		behaviorOrd = pkt.behaviorOrd;
		selectedEntityId = pkt.selectedEntityId;
		status = pkt.status == null ? "" : pkt.status;
		hasGps = pkt.hasGps;
		gpsX = pkt.gpsX;
		gpsY = pkt.gpsY;
		gpsZ = pkt.gpsZ;
		iffCode = pkt.iffCode;
		profileOrd = pkt.profileOrd;
		cruiseAlt = pkt.cruiseAlt;
		selectedMask = pkt.selectedMask;
		strips = pkt.strips == null ? java.util.List.of() : pkt.strips;
	}

	public static void clear() {
		fireAsk = false;
		boundCount = 0;
		status = "";
		selectedEntityId = 0;
		hasGps = false;
		gpsX = 0;
		gpsY = 0;
		gpsZ = 0;
		iffCode = 0;
		profileOrd = 0;
		cruiseAlt = Double.NaN;
		selectedMask = 1;
		strips = java.util.List.of();
	}
}
