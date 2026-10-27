package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.tac.TacV;

/**
 * One tick's decision of the ship AI. Either a goal to sail to along a route ({@code route}: the navigation follows it, SH-NAV) or a
 * heading and speed to hold now (through the safety guard). Weapons: the gun at {@code gunAim} (the game solves each turret's ballistics
 * and arc), an anti-ship salvo of {@code asm} rounds at the surface target, one surface-to-air round at the aircraft. Top-level data class.
 */
public final class ShipCommand {
	public ShipMode mode;
	public boolean route;
	public TacV goal = TacV.ZERO;
	public double heading, speed;
	public boolean fireGun, fireSam;
	public TacV gunAim;
	public int asm;
	public String why = "";

	public ShipCommand(ShipMode mode, String why) {
		this.mode = mode;
		this.why = why;
	}
}
