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

	public DsWeaponSlot(DsWeaponChannel channel, BlockPos pos, int rackKind, boolean loaded) {
		this.channel = channel;
		this.pos = pos.immutable();
		this.rackKind = rackKind;
		this.loaded = loaded;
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
}
