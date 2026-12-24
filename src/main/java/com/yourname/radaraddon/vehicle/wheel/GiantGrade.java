package com.yourname.radaraddon.vehicle.wheel;

/** Immutable contact snapshot. Only the server tick may inspect or change blocks. */
public record GiantGrade(WheelVec lip, WheelVec heading, double halfWidth, double lead, long stamp) {
	public static final int MAX_BLOCKS = 16;
	private static final double HALF_TRACK = 2.0;
	private static final long MAX_AGE = 150_000_000L;

	public static GiantGrade capture(WheelBodyState body, WheelSpec[] specs, WheelStepResult result, long stamp) {
		if (result.contacts() == 0 || !body.vel().finite() || body.rot().m11 < 0.94 || Math.abs(body.vel().y) > 2.5) return null;
		WheelVec dir = null;
		double nose = Double.NEGATIVE_INFINITY, lo = Double.POSITIVE_INFINITY, hi = -lo, bottom = 0;
		boolean drivenContact = false;
		for (int i = 0; i < specs.length; i++) {
			WheelSpec s = specs[i];
			if (s.kind() != WheelKind.TRACK_GIANT) continue;
			if (s.deckId() > 0) return null;
			WheelCommand cmd = s.cmd();
			if (!cmd.driving() || cmd.stowed() || cmd.brake() > 0 || Math.abs(cmd.driveSpeed()) < 0.1) continue;
			WheelVec axis = s.forwardShip().mul(Math.signum(cmd.driveSpeed()));
			if (!axis.finite()) return null;
			if (dir == null) dir = axis;
			else if (dir.dot(axis) < 0.99) return null; // pivot or incompatible modules
			if (result.normalLoad()[i] > 0) drivenContact = true;
			double side = s.anchorShip().dot(dir.cross(WheelVec.UP));
			lo = Math.min(lo, side);
			hi = Math.max(hi, side);
			double reach = 1.0;
			double[] shoe = s.ground() == null ? null : s.ground().shoe;
			if (shoe != null) for (int j = 0; j + 2 < shoe.length; j += 3)
				reach = Math.max(reach, shoe[j] * Math.signum(cmd.driveSpeed()) + shoe[j + 2]);
			double end = s.anchorShip().dot(dir) + Math.min(GiantShoe.SHOE_REACH_MAX, reach);
			if (end > nose) {
				nose = end;
				bottom = s.anchorShip().y - s.kind().anchorY - cmd.extension();
			}
		}
		if (!drivenContact || dir == null || hi - lo > 14.0) return null;
		WheelVec f = body.dirToWorld(dir).reject(WheelVec.UP).normalize(WheelVec.ZERO);
		double speed = body.vel().dot(f);
		if (speed < -0.35 || speed > 14 || !Double.isFinite(speed) || f.dot(f) < 0.99) return null;
		WheelVec lip = body.toWorld(dir.mul(nose).addScaled(dir.cross(WheelVec.UP), (lo + hi) * 0.5).addScaled(WheelVec.UP, bottom));
		if (!lip.finite() || Math.abs(lip.x) > 30_000_000 || Math.abs(lip.z) > 30_000_000) return null;
		return new GiantGrade(lip, f, (hi - lo) * 0.5 + HALF_TRACK, 0.62 + Math.max(0, speed) * 0.08, stamp);
	}

	/** Visit integer columns exactly once, also when turning or driving diagonally. */
	public int sweep(TrackCrushWorld world, long now, int[] xyz) {
		if (now < stamp || now - stamp > MAX_AGE || xyz.length < MAX_BLOCKS * 3) return 0;
		int y = (int) Math.floor(lip.y + 0.45);
		double deep = 2.2;
		double dx = halfWidth * Math.abs(heading.z) + deep * Math.abs(heading.x);
		double dz = halfWidth * Math.abs(heading.x) + deep * Math.abs(heading.z);
		int count = 0;
		for (int x = (int) Math.floor(lip.x - dx); x <= Math.floor(lip.x + dx); x++)
			for (int z = (int) Math.floor(lip.z - dz); z <= Math.floor(lip.z + dz); z++) {
				double a = x + 0.5 - lip.x, b = z + 0.5 - lip.z;
				double along = a * heading.x + b * heading.z;
				if (along < -deep || along > lead || Math.abs(a * heading.z - b * heading.x) > halfWidth) continue;
				if (!world.loaded(x, y, z) || !world.solid(x, y, z) || !world.solid(x, y - 1, z)) continue;
				int height = world.solid(x, y + 1, z) ? 2 : 1;
				if (count + height > MAX_BLOCKS || !lowCrest(world, x, y, z, height)) continue;
				for (int h = height - 1; h >= 0; h--) {
					xyz[3 * count] = x;
					xyz[3 * count + 1] = y + h;
					xyz[3 * count + 2] = z;
					count++;
				}
				if (count == MAX_BLOCKS) return count;
			}
		return count;
	}

	private boolean lowCrest(TrackCrushWorld w, int x, int y, int z, int height) {
		// Need clear space above AND a return to grade ahead. Never tunnel into a hill.
		for (int h = 0; h <= height; h++) {
			TrackCrushBlock b = w.block(x, y + h, z, 1);
			if (h == height) {
				if (!b.loaded() || b.solid() || b.blockEntity() || b.fluid() || b.guarded() || b.onShip()) return false;
			} else if (!canCut(b)) return false;
		}
		for (int step = 1; step <= 5; step++) {
			int ax = x + (int) Math.round(heading.x * step), az = z + (int) Math.round(heading.z * step);
			if (!w.loaded(ax, y, az)) return false;
			if (!w.solid(ax, y, az)) return true;
			if (w.solid(ax, y + 2, az)) return false;
		}
		return false;
	}

	public static boolean canCut(TrackCrushBlock b) {
		return TrackCrush.eligible(b, TrackCrushTier.GIANT) && !b.tree() && b.hardness() <= 2.0;
	}
}
