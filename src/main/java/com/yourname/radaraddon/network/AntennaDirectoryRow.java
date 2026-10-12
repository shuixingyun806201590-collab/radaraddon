package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;

/**
 * 天线名录行。必须独立顶层类，禁止 {@code AntennaDirectoryPacket$Row}。
 */
public record AntennaDirectoryRow(BlockPos pos, String callsign, float distM, String shipLabel, byte drive,
		String occupant, boolean mine, boolean myExcl, boolean otherExcl,
		boolean share, boolean canBind) {
	public String driveLabel() {
		return switch (drive) {
			case 1 -> "TWS";
			case 2 -> "STARE";
			default -> "SPIN";
		};
	}
}
