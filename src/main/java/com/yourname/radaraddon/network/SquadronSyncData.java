package com.yourname.radaraddon.network;

import com.yourname.radaraddon.airstrike.Squadron;
import com.yourname.radaraddon.airstrike.Waypoint;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 中队同步载荷。必须独立顶层类，禁止 {@code SquadronSyncPacket$SquadronData}。
 */
public final class SquadronSyncData {
	public UUID id;
	public String callsign;
	public Squadron.State state;
	public double centerX, centerY, centerZ;
	public double holdX, holdZ;
	public double orbitAngle;
	public final List<Vec3> planePositions = new ArrayList<>();
	public final List<Float> planeYaws = new ArrayList<>();
	public final List<Boolean> planeVisible = new ArrayList<>();
	public final List<Waypoint> waypoints = new ArrayList<>();
}
