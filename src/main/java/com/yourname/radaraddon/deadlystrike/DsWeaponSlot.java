package com.yourname.radaraddon.deadlystrike;

import net.minecraft.core.BlockPos;

/**
 * 船上一个可发射位。顶层类。
 */
public final class DsWeaponSlot {

	public final DsWeaponChannel channel;
	public final BlockPos pos;
	public final int rackKind;
	public final boolean loaded;
	/** -1 means unknown; it never means unlimited ammunition. */
	public final int ammunition;

	public DsWeaponSlot(DsWeaponChannel channel, BlockPos pos, int rackKind, boolean loaded) {
		this(channel, pos, rackKind, loaded, -1);
	}

	public DsWeaponSlot(DsWeaponChannel channel, BlockPos pos, int rackKind, boolean loaded, int ammunition) {
		this.channel = channel;
		this.pos = pos.immutable();
		this.rackKind = rackKind;
		this.ammunition = Math.max(-1, ammunition);
		this.loaded = loaded && ammunition != 0;
	}

	/** Fleet rounds keep their own kind here (60..77, names on the DS console); the AI rules use the old kind they shared. */
	private int base() {
		return com.yourname.radaraddon.fleet.FleetRackKinds.base(rackKind);
	}

	public boolean airToAir() {
		int rackKind = base();
		return com.yourname.radaraddon.fleet.FleetRackKinds.isCloseIr(rackKind) || rackKind == 14 || rackKind == 17 || rackKind == 20;
	}

	public boolean closeAam() {
		int rackKind = base();
		return com.yourname.radaraddon.fleet.FleetRackKinds.isCloseIr(rackKind);
	}

	public boolean farAam() {
		int rackKind = base();
		return rackKind == 14 || rackKind == 17 || rackKind == 20;
	}

    public boolean surfaceStrike() { int rackKind = base(); return rackKind == 10 || rackKind == 11; }

	public boolean samLike() {
		int rackKind = base();
		return rackKind == 10 || rackKind == 11 || rackKind == 12 || rackKind == 21;
	}

	public boolean littleBomb() {
		int rackKind = base();
		return rackKind == 44;
	}

	public boolean agm() {
		// 46 = Kh-38MT: imaging (infrared) AGM, fired through the optical AI launch like the other AGMs.
		int rackKind = base();
		return rackKind == 7 || rackKind == 8 || rackKind == 9 || rackKind == 18 || rackKind == 19 || rackKind == 46;
	}

	public boolean arm() {
		int rackKind = base();
		return rackKind == 15;
	}

	public boolean pgm() {
		int rackKind = base();
		return rackKind == 0 || rackKind == 1 || rackKind == 3 || rackKind == 4 || rackKind == 5 || rackKind == 6
				|| rackKind == 28 || rackKind == 30 || rackKind == 33;
	}

	public boolean torpedo() {
		return rackKind == KIND_TORPEDO;
	}

	public boolean airMine() {
		int rackKind = base();
		return rackKind == 36 || rackKind == 37 || rackKind == 38;
	}

	public boolean mineRail() {
		return rackKind == KIND_MINE_RAIL;
	}

	public static final int KIND_TORPEDO = 50;
	public static final int KIND_MINE_RAIL = 51;
    public static final int KIND_SMOKE = 52;
    public boolean smoke() { return rackKind == KIND_SMOKE; }
}
