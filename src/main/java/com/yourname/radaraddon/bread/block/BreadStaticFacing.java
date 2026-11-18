package com.yourname.radaraddon.bread.block;

/**
 * BREAD-B1: how a static bread block orients itself (as in the decompiled mianbao classes).
 * <ul>
 * <li>{@link #NONE}: no state properties (the three camo blocks).</li>
 * <li>{@link #HORIZONTAL}: {@code HORIZONTAL_FACING}, placed facing the player (opposite of the player's horizontal look).</li>
 * <li>{@link #DIRECTIONAL}: {@code FACING} (6 directions), placed opposite of the nearest looking direction (flags).</li>
 * <li>{@link #FACE_ATTACHED}: {@code HORIZONTAL_FACING} + {@code ATTACH_FACE}, placed like a lever (forest camo net).</li>
 * </ul>
 */
public enum BreadStaticFacing {
	NONE,
	HORIZONTAL,
	DIRECTIONAL,
	FACE_ATTACHED
}
