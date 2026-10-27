package com.yourname.radaraddon.client.observer.replay;

/** Shared decoder/recorder bounds. Estimated retained heap is capped well below 256 MiB. */
public final class ReplayLimits {
    /** 4 adds visual material states per hull cell; still reads recordings 1–3. */
    public static final int VERSION = 4;
    public static final int MAX_MATERIALS_PER_BLOCK = 32;
    public static final int MAX_MATERIAL_KEY_BYTES = 64;
    public static final int MAX_MATERIAL_STATE_BYTES = 1024;
    public static final int MAX_BODIES = 128;
    public static final int MAX_BLOCKS = 65_536;
    public static final int MAX_BLOCKS_PER_BODY = 16_384;
    public static final int MAX_FRAMES = 6_001;
    public static final int MAX_PROJECTILES = 256;
    public static final long MAX_DURATION_MS = 600_000;
    public static final long MAX_MEMORY_BYTES = 96L * 1024 * 1024;
    public static final long MAX_DECODED_BYTES = 128L * 1024 * 1024;
    public static final long MAX_FILE_BYTES = 96L * 1024 * 1024;
    public static final int MAX_DIRECTORY_FILES = 128;
    public static final int MAX_SCAN_CELLS = 2_000_000;
    public static final int SCAN_CELLS_PER_TICK = 2_048;
    public static final int GEOMETRY_SYNC_GRACE_TICKS = 100;
    public static final double MAX_WORLD_COORD = 30_000_000;
    public static final int MAX_KINDS = 256;
    public static final int MAX_MUNITIONS = 65_536;
    public static final double MAX_SPEED = 20_000;
    /** Retained heap per recorded item (object headers, references, ReplayVec3s); kind strings and UUIDs are shared. */
    public static final long FRAME_BYTES = 160, POSE_BYTES = 224, SHOT_BYTES = 128, VANISH_BYTES = 88, MUNITION_BYTES = 192;
    private ReplayLimits() {}
}
