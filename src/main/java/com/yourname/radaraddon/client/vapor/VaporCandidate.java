package com.yourname.radaraddon.client.vapor;

import net.minecraft.world.phys.Vec3;

import java.util.Comparator;

/** VAPOR-1: a ship considered this tick (tick quantities), sorted nearest first. */
public record VaporCandidate(Object ship, long id, Vec3 pos, Vec3 velocity, double speed, double distanceSquared) {
	public static final Comparator<VaporCandidate> NEAREST = Comparator.comparingDouble(VaporCandidate::distanceSquared);
}
