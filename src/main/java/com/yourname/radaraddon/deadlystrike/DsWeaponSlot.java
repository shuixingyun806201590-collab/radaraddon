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

	public boolean airToAir() {
		return rackKind == 13 || rackKind == 14 || rackKind == 16 || rackKind == 17 || rackKind == 20;
	}

	public boolean closeAam() {
		return rackKind == 13 || rackKind == 16;
	}

	public boolean farAam() {
		return rackKind == 14 || rackKind == 17 || rackKind == 20;
	}

    public boolean surfaceStrike() { return rackKind == 10 || rackKind == 11; }

	public boolean samLike() {
		return rackKind == 10 || rackKind == 11 || rackKind == 12 || rackKind == 21;
	}

	public boolean littleBomb() {
		return rackKind == 44;
	}

	public boolean agm() {
		// 46 = Kh-38MT: imaging (infrared) AGM, fired through the optical AI launch like the other AGMs.
		return rackKind == 7 || rackKind == 8 || rackKind == 9 || rackKind == 18 || rackKind == 19 || rackKind == 46;
	}

	public boolean arm() {
		return rackKind == 15;
	}

	public boolean pgm() {
		return rackKind == 0 || rackKind == 1 || rackKind == 3 || rackKind == 4 || rackKind == 5 || rackKind == 6
				|| rackKind == 28 || rackKind == 30 || rackKind == 33;
	}

	public boolean torpedo() {
		return rackKind == KIND_TORPEDO;
	}

	public boolean airMine() {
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
