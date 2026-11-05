package com.yourname.radaraddon.crane.rig;

/**
 * RIG-6 (PL-013 flat crane): which face of the crane base drives what, and which way - pure rules, no Minecraft classes
 * (directions as Minecraft's 3D data values: down 0, up 1, north 2, south 3, west 4, east 5).
 * <ul>
 *   <li>The crane stands on the top face; the front (a horizontal face, toward whoever placed it) takes the redstone for
 *       assembly; the bottom is the base's own Create shaft and slews; the back luffs, the left extends the boom, the right
 *       hoists. Left and right as seen standing in front of the front face, looking at it.</li>
 *   <li>Every face reads its shaft the same way: {@code rpm(face, s) = convertToDirection(s, opposite(face))}, so a
 *       creative motor whose shaft points into the base, set to v, reads v on every face; on the bottom that is the base's
 *       own speed, so the slew turns as in RIG-3 (with a mechanical bearing facing up on the same shaft).</li>
 * </ul>
 * Top-level class.
 */
public final class CraneBaseFaceMath {

	public static final int DOWN = 0, UP = 1, NORTH = 2, SOUTH = 3, WEST = 4, EAST = 5;

	private CraneBaseFaceMath() {
	}

	/** Positive axis direction (up, south, east): +1, else -1 - Minecraft's Direction.getAxisDirection().getStep(). */
	public static int step(int dir) {
		return (dir & 1) == 1 ? 1 : -1;
	}

	public static int opposite(int dir) {
		return dir ^ 1;
	}

	static boolean horizontal(int dir) {
		return dir >= NORTH && dir <= EAST;
	}

	/** A quarter turn clockwise seen from above (north to east), as Direction.getClockWise(); -1 for up / down. */
	static int clockwise(int dir) {
		switch (dir) {
			case NORTH:
				return EAST;
			case EAST:
				return SOUTH;
			case SOUTH:
				return WEST;
			case WEST:
				return NORTH;
			default:
				return -1;
		}
	}

	/** Left of a player standing at the front face, looking at it (front north: east). */
	public static int left(int front) {
		return clockwise(front);
	}

	/** Right of a player standing at the front face, looking at it (front north: west). */
	public static int right(int front) {
		return opposite(clockwise(front));
	}

	public static int back(int front) {
		return opposite(front);
	}

	/** The face that drives this source (CraneRigLayout ROOT / LUFF / SLIDE / HOIST); -1 for any other value. */
	public static int face(int source, int front) {
		if (!horizontal(front)) {
			return -1;
		}
		switch (source) {
			case CraneRigLayout.ROOT:
				return DOWN;
			case CraneRigLayout.LUFF:
				return back(front);
			case CraneRigLayout.SLIDE:
				return left(front);
			case CraneRigLayout.HOIST:
				return right(front);
			default:
				return -1;
		}
	}

	/**
	 * GAN-2: the face of a gantry base that drives this source, the base travelling toward {@code travel} (horizontal):
	 * as seen standing behind it looking along the rail - the back is its own shaft (travel), the left the slide /
	 * trolley, the right the hoist; the luff has no face (a drive block's luff channel). -1 otherwise.
	 */
	public static int gantryFace(int source, int travel) {
		if (!horizontal(travel)) {
			return -1;
		}
		switch (source) {
			case CraneRigLayout.ROOT:
				return opposite(travel);
			case CraneRigLayout.SLIDE:
				return opposite(clockwise(travel));
			case CraneRigLayout.HOIST:
				return clockwise(travel);
			default:
				return -1;
		}
	}

	/** The source a face drives, -1 for the front and the top (no shaft there). */
	public static int source(int face, int front) {
		for (int k = CraneRigLayout.ROOT; k <= CraneRigLayout.HOIST; k++) {
			if (face(k, front) == face) {
				return k;
			}
		}
		return -1;
	}

	/**
	 * This face's speed from the Create axis speed of the shaft touching it: Create's convertToDirection(s, opposite(face))
	 * - positive when the shaft turns clockwise seen from outside, looking at the face.
	 */
	public static float rpm(int face, float axisSpeed) {
		return step(opposite(face)) > 0 ? axisSpeed : -axisSpeed;
	}

	/**
	 * A gearbox's speed factor toward one of its faces, given the face its drive comes in from - Create's
	 * RotationPropagator.getAxisModifier for a GearboxBlockEntity (javap, Create 0.5.1): the same axis keeps the sign on
	 * the source face and flips it on the far one; a side face flips it when it points the same way along its axis as the
	 * source face does along its own.
	 */
	public static float gearboxModifier(int toward, int source) {
		if ((toward >> 1) == (source >> 1)) {
			return toward == source ? 1.0F : -1.0F;
		}
		return step(toward) == step(source) ? -1.0F : 1.0F;
	}
}
