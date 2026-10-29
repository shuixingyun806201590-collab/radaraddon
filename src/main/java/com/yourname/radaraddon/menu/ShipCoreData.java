package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.ship.ShipAttackLog;
import com.yourname.radaraddon.ai.ship.ShipDriver;
import com.yourname.radaraddon.ai.ship.ShipGuns;
import com.yourname.radaraddon.ai.ship.ShipPilot;
import com.yourname.radaraddon.ai.ship.core.ShipCoreBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerData;

/**
 * The ship AI core screen's synced numbers (SH-3). Vanilla sends container data as 16-bit values, so every slot is a short: angles in
 * degrees, speed x10, distances in metres capped, coordinates split into a high and a low half ({@link #hi} / {@link #lo}; ShipCoreMenu.getInt
 * joins them). Read on the server from the core block entity and the hull's pilot (ShipDriver) every sync. Top-level class.
 */
public final class ShipCoreData implements ContainerData {
	public static final int ON = 0, ORDER = 1, ROE = 2, RADIUS = 3, UNSET = 4, FLOWN = 5, MAY_EDIT = 6, HEADING = 7, SPEED10 = 8, MODE = 9,
			TARGET_KIND = 10, TARGET_DIST = 11, GUNS = 12, GUNS_LOADED = 13, GUNS_LAID = 14, ASM = 15, SAM = 16, GOAL_SET = 17, GOAL_X_HI = 18,
			GOAL_X_LO = 19, GOAL_Z_HI = 20, GOAL_Z_LO = 21, CENTRE_SET = 22, CX_HI = 23, CX_LO = 24, CZ_HI = 25, CZ_LO = 26, OWN_IFF = 27,
			ATTACKED = 28, OWNER_SET = 29, AIR_DIST = 30, SHOTS = 31, DRAFT = 32, SUBMERSION = 33, BUOY_FACTOR10 = 34, COUNT = 35;
	/** FLOWN codes (ShipDriver.ownedStatus). */
	public static final int FLOWN_NO = 0, FLOWN_YES = 1, FLOWN_NO_HULL = 2, FLOWN_CAMPAIGN = 3, FLOWN_TAOV = 4, FLOWN_OFF = 5, FLOWN_NO_OWNER = 6;
	/** Target kinds. */
	public static final int T_NONE = 0, T_SHIP = 1, T_PLAYER = 2;

	private final ServerLevel level;
	private final ShipCoreBlockEntity core;
	private final ServerPlayer viewer;

	public ShipCoreData(ServerLevel level, ShipCoreBlockEntity core, ServerPlayer viewer) {
		this.level = level;
		this.core = core;
		this.viewer = viewer;
	}

	@Override
	public int get(int index) {
		long sid = VsPhysics.shipId(VsPhysics.shipAt(level, core.getBlockPos()));
		ShipPilot p = sid > 0 ? ShipDriver.pilot(sid) : null;
		switch (index) {
			case ON: return core.on() ? 1 : 0;
			case ORDER: return core.order().ordinal();
			case ROE: return core.roe().ordinal();
			case RADIUS: return core.radius();
			case UNSET: return core.engageUnset() ? 1 : 0;
			case FLOWN: return ShipDriver.ownedStatus(level, sid, core);
			case MAY_EDIT: return viewer != null && (viewer.hasPermissions(2) || (core.owner() != null && core.owner().equals(viewer.getUUID()))) ? 1 : 0;
			case HEADING: return p == null || Double.isNaN(p.heading()) ? -1 : (int) Math.floorMod(Math.round(Math.toDegrees(p.heading())), 360L);
			case SPEED10: return p == null ? 0 : clampShort(Math.round(p.speed() * 10));
			case MODE: return p == null || p.cmd == null ? 0 : p.cmd.mode.ordinal() + 1;
			case TARGET_KIND: return p == null ? T_NONE : p.targetKind();
			case TARGET_DIST: return p == null ? 0 : clampShort(Math.round(p.targetDist()));
			case AIR_DIST: return p == null ? 0 : clampShort(Math.round(p.airDist()));
			case GUNS: return guns(p) == null ? 0 : guns(p).total;
			case GUNS_LOADED: return guns(p) == null ? 0 : guns(p).loaded;
			case GUNS_LAID: return guns(p) == null ? 0 : guns(p).laid;
			case SHOTS: return guns(p) == null ? 0 : clampShort(guns(p).shots);
			case ASM: return p == null ? 0 : p.asm();
			case SAM: return p == null ? 0 : p.sam();
			case GOAL_SET: return core.goalSet() ? 1 : 0;
			case GOAL_X_HI: return hi(core.goalX());
			case GOAL_X_LO: return lo(core.goalX());
			case GOAL_Z_HI: return hi(core.goalZ());
			case GOAL_Z_LO: return lo(core.goalZ());
			case CENTRE_SET: return core.centreSet() ? 1 : 0;
			case CX_HI: return hi(core.centreX());
			case CX_LO: return lo(core.centreX());
			case CZ_HI: return hi(core.centreZ());
			case CZ_LO: return lo(core.centreZ());
			case OWN_IFF: return sid > 0 ? IffRegistry.get(level, sid) : 0;
			case ATTACKED: return sid > 0 && ShipAttackLog.attacked(sid, level.getGameTime()) ? 1 : 0;
			case OWNER_SET: return core.owner() != null ? 1 : 0;
			case DRAFT: return core.draft();
			case SUBMERSION: return p == null ? -1 : (int) Math.round(p.submersion() * 100);
			case BUOY_FACTOR10: return p == null ? 0 : clampShort(Math.round(p.buoyantFactor() * 10));
			default: return 0;
		}
	}

	private static ShipGuns guns(ShipPilot p) {
		return p == null ? null : p.guns();
	}

	@Override
	public void set(int index, int value) {
	}

	@Override
	public int getCount() {
		return COUNT;
	}

	public static int hi(int v) {
		return v >> 16;
	}

	public static int lo(int v) {
		return (short) (v & 0xFFFF);
	}

	static int clampShort(long v) {
		return (int) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v));
	}
}
