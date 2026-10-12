package com.yourname.radaraddon.wingman;

import net.minecraft.network.FriendlyByteBuf;

/**
 * 站台四机状态条。必须独立顶层类，禁止塞进 EventBus / Screen / 数据包内部 record。
 */
public final class WingmanStripSnap {

	public static final int PHASE_EMPTY = 0;
	public static final int PHASE_DECK = 1;
	public static final int PHASE_AIR = 2;
	public static final int PHASE_RTB = 3;
	public static final int PHASE_LOST = 4;
	/** 塞进已有 {@code powerFlags} 字节，不改包形状。 */
	public static final int FLAG_AESA = 8;

	public static final WingmanStripSnap EMPTY = new WingmanStripSnap(false, 0, 0f, 0f, 0f, 0, 0, 0, 0f, 0f, PHASE_EMPTY);

	public final boolean alive;
	public final int entityId;
	public final float ias;
	public final float alt;
	public final float hdg;
	public final int stores;
	public final int modeOrd;
	public final int behaviorOrd;
	public final float x;
	public final float z;
	public final int phase;
	public final int energyPct;
	public final int powerFlags;

	public WingmanStripSnap(boolean alive, int entityId, float ias, float alt, float hdg,
							int stores, int modeOrd, int behaviorOrd) {
		this(alive, entityId, ias, alt, hdg, stores, modeOrd, behaviorOrd, 0f, 0f, PHASE_EMPTY);
	}

	public WingmanStripSnap(boolean alive, int entityId, float ias, float alt, float hdg,
							int stores, int modeOrd, int behaviorOrd, float x, float z) {
		this(alive, entityId, ias, alt, hdg, stores, modeOrd, behaviorOrd, x, z, PHASE_EMPTY);
	}

	public WingmanStripSnap(boolean alive, int entityId, float ias, float alt, float hdg,
							int stores, int modeOrd, int behaviorOrd, float x, float z, int phase) {
		this(alive, entityId, ias, alt, hdg, stores, modeOrd, behaviorOrd, x, z, phase, 0, 0);
	}

	public WingmanStripSnap(boolean alive, int entityId, float ias, float alt, float hdg,
							int stores, int modeOrd, int behaviorOrd, float x, float z, int phase,
							int energyPct, int powerFlags) {
		this.alive = alive;
		this.entityId = entityId;
		this.ias = ias;
		this.alt = alt;
		this.hdg = hdg;
		this.stores = stores;
		this.modeOrd = modeOrd;
		this.behaviorOrd = behaviorOrd;
		this.x = x;
		this.z = z;
		this.phase = phase;
		this.energyPct = Math.max(0, Math.min(100, energyPct));
		this.powerFlags = powerFlags;
	}

	public static WingmanStripSnap of(LoyalWingmanEntity wm) {
		if (wm == null || !wm.isAlive()) return EMPTY;
		float ias = (float) (wm.getDeltaMovement().horizontalDistance() * 20.0);
		int stores = WingmanBehaviors.storeCount(wm);
		int phase = wm.isCrashing() ? PHASE_LOST
				: (wm.getMode() == WingmanMode.RTB ? PHASE_RTB : PHASE_AIR);
		int flags = wm.lastPowerFlags;
		if (WingmanSensorTick.hasAesa(wm)) flags |= FLAG_AESA;
		return new WingmanStripSnap(true, wm.getId(), ias, (float) wm.getY(), wm.getYRot(),
				stores, wm.getMode().ordinal(), wm.behavior.ordinal(),
				(float) wm.getX(), (float) wm.getZ(), phase, wm.lastEnergyPct, flags);
	}

	public boolean hasAesa() {
		return (powerFlags & FLAG_AESA) != 0;
	}

	public static WingmanStripSnap onDeck(float x, float z) {
		return new WingmanStripSnap(false, 0, 0f, 0f, 0f, 0, 0, 0, x, z, PHASE_DECK);
	}

	public static WingmanStripSnap lost(float x, float z) {
		return new WingmanStripSnap(false, 0, 0f, 0f, 0f, 0, 0, 0, x, z, PHASE_LOST);
	}

	public boolean airborne() {
		return phase == PHASE_AIR || phase == PHASE_RTB;
	}

	public static void write(FriendlyByteBuf buf, WingmanStripSnap s) {
		if (s == null) s = EMPTY;
		buf.writeBoolean(s.alive);
		buf.writeVarInt(s.entityId);
		buf.writeFloat(s.ias);
		buf.writeFloat(s.alt);
		buf.writeFloat(s.hdg);
		buf.writeVarInt(s.stores);
		buf.writeVarInt(s.modeOrd);
		buf.writeVarInt(s.behaviorOrd);
		buf.writeFloat(s.x);
		buf.writeFloat(s.z);
		buf.writeByte(s.phase);
		buf.writeByte(s.energyPct);
		buf.writeByte(s.powerFlags);
	}

	public static WingmanStripSnap read(FriendlyByteBuf buf) {
		boolean alive = buf.readBoolean();
		int id = buf.readVarInt();
		float ias = buf.readFloat();
		float alt = buf.readFloat();
		float hdg = buf.readFloat();
		int stores = buf.readVarInt();
		int mode = buf.readVarInt();
		int beh = buf.readVarInt();
		float x = buf.readFloat();
		float z = buf.readFloat();
		int phase = buf.readByte();
		int energyPct = buf.readUnsignedByte();
		int powerFlags = buf.readUnsignedByte();
		return new WingmanStripSnap(alive, id, ias, alt, hdg, stores, mode, beh, x, z, phase, energyPct, powerFlags);
	}

	public String phaseZh() {
		return switch (phase) {
			case PHASE_DECK -> "甲板";
			case PHASE_AIR -> "空中";
			case PHASE_RTB -> "返航";
			case PHASE_LOST -> "失联";
			default -> "——";
		};
	}

	public String line(int slot) {
		if (phase == PHASE_DECK) {
			return "WM-" + (slot + 1) + "  甲板";
		}
		if (phase == PHASE_LOST) {
			return "WM-" + (slot + 1) + "  失联";
		}
		if (!alive) {
			return "WM-" + (slot + 1) + "  ——";
		}
		return String.format("WM-%d  %3.0f  ALT %3.0f  HDG %03.0f  %s  %s  %s  %d",
				slot + 1, (double) ias, (double) alt, (double) hdg,
				phaseZh(),
				WingmanMode.byOrdinal(modeOrd).labelZh(),
				WingmanBehaviorKind.byOrdinal(behaviorOrd).labelZh(),
				stores);
	}
}
