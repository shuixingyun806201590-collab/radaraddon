package com.yourname.radaraddon.tank;

import java.util.List;

public record TankWeaponScan(List<TankWeaponEntry> primaries, List<TankWeaponEntry> secondaries, String loadedShell) {
	public static final TankWeaponScan EMPTY = new TankWeaponScan(List.of(), List.of(), "");
}
