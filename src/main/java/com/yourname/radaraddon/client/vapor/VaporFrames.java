package com.yourname.radaraddon.client.vapor;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

/** VAPOR-1b: part frames (origin + local axes in world) for ships and, through {@link VaporContraptions}, contraptions. */
final class VaporFrames {
	private static int create = -1;

	private VaporFrames() {}

	static boolean createLoaded() {
		if (create < 0) create = ModList.get() != null && ModList.get().isLoaded("create") ? 1 : 0;
		return create == 1;
	}

	/** Fills {@code out} for the part; {@code render}: VS render transform and the contraption at {@code partial}, else tick. */
	static boolean frame(VaporPart p, boolean render, float partial, double[] out) {
		WingScanEntry s = p.scan;
		if (s == null || !s.boundsKnown) return false;
		if (p.contraption != null) return createLoaded() && VaporContraptions.frame(p.contraption, p.ship, s, render ? partial : 1f, render, out);
		Vec3 o = VsPhysics.pointToWorld(p.ship, new Vec3(s.minX, s.minY, s.minZ), render);
		Vec3 x = VsPhysics.pointToWorld(p.ship, new Vec3(s.minX + 1, s.minY, s.minZ), render);
		Vec3 y = VsPhysics.pointToWorld(p.ship, new Vec3(s.minX, s.minY + 1, s.minZ), render);
		Vec3 z = VsPhysics.pointToWorld(p.ship, new Vec3(s.minX, s.minY, s.minZ + 1), render);
		if (o == null || x == null || y == null || z == null) return false;
		set(out, o, x, y, z);
		return true;
	}

	static void set(double[] out, Vec3 o, Vec3 x, Vec3 y, Vec3 z) {
		out[0] = o.x; out[1] = o.y; out[2] = o.z;
		out[3] = x.x - o.x; out[4] = x.y - o.y; out[5] = x.z - o.z;
		out[6] = y.x - o.x; out[7] = y.y - o.y; out[8] = y.z - o.z;
		out[9] = z.x - o.x; out[10] = z.y - o.y; out[11] = z.z - o.z;
	}
}
