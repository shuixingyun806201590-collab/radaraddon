package com.yourname.radaraddon.observer.record;

/**
 * OBS-07 server recording bounds (user 11-06: "管理能用的指令 直接开始录制战局 … 全服玩家的VS载具都得确保被录到 … 最多能保存2小时的回放").
 * Sizes measured by tools/ai/test_replay_record.py (synthetic hulls/rounds, gzip): a 5-minute segment with 12 crewed hulls, 10 AI hulls
 * and 30 rounds is ~2.3 MiB, with 40/40/120 ~8.4 MiB; two hours of the busy case ~200 MiB. Pure Java, no Minecraft types.
 */
public final class ReplayRecordLimits {
    /** One frame every 4 server ticks (5 Hz): crewed hulls and every round, each frame. */
    public static final int FRAME_TICKS = 4;
    /** Hulls nobody rides (AI, parked) farther than NEAR_CREW from every crewed hull: every 5th frame (1 Hz). */
    public static final int AI_EVERY_FRAMES = 5;
    public static final double NEAR_CREW = 512;
    /** Uncrewed hulls per frame (nearest to crew first) and the body slots they may take in a segment; the rest are kept for crew. */
    public static final int MAX_UNCREWED_PER_FRAME = 64, UNCREWED_BODY_SLOTS = 96;
    /** Two hours of server ticks; the recording stops itself there. */
    public static final long MAX_TICKS = 2L * 60 * 60 * 20;
    /** A segment is one .rarpl file the existing client codec reads (≤ 10 min, ≤ 6001 frames, 96 MiB decoded budget). */
    public static final long SEGMENT_MAX_MS = 300_000;
    public static final int SEGMENT_MAX_FRAMES = 1_501;
    /** The client decoder's retained-object budget is 96 MiB (ReplayLimits.MAX_MEMORY_BYTES); the segment rolls before 88 MiB. */
    public static final long SEGMENT_DECODED_BUDGET = 88L * 1024 * 1024;
    /** Mirrors of ReplayLimits (client codec v4): checked by the test against the client source. */
    public static final int FILE_VERSION = 5, MAX_BODIES = 128, MAX_SHOTS = 256, MAX_KINDS = 256, MAX_MUNITIONS = 65_536;
    public static final long MAX_FILE_BYTES = 96L * 1024 * 1024;
    public static final double MAX_WORLD_COORD = 30_000_000, MAX_SPEED = 20_000, MAX_AXIS = 100, MAX_SIZE = 4096;
    public static final int MAX_DECOYS = 64;
    /** Reader cost model (ReplayIO.read): per frame / pose / shot / vanish / munition row / body, plus 48 + 2 per char of each string. */
    public static final long FRAME_COST = 160, POSE_COST = 256, SHOT_COST = 128, VANISH_COST = 88, MUNITION_COST = 192, BODY_COST = 392;
    /** One recording stops at 768 MiB on disk; all server recordings together are kept under 2 GiB (oldest finished deleted first). */
    public static final long MAX_RECORDING_BYTES = 768L * 1024 * 1024, RETAIN_BYTES = 2L * 1024 * 1024 * 1024;
    /** Frames waiting for the IO thread; past this the tick skips sampling (counted as dropped) instead of blocking. */
    public static final long MAX_PENDING_IO_BYTES = 16L * 1024 * 1024;
    /** Tick budget per sampling tick; three frames over it skip uncrewed hulls for DEGRADE_FRAMES frames (crew is never skipped). */
    public static final long SAMPLE_BUDGET_NANOS = 2_000_000;
    public static final int DEGRADE_FRAMES = 25, DEGRADE_AFTER = 3;
    /** Rounds registered while recording (entity id -> dimension). */
    public static final int MAX_LAUNCHES = 4_096;
    /** Server recordings listed to a client, segments per listed recording. */
    public static final int MAX_LISTED = 32, MAX_LISTED_SEGMENTS = 48;
    public static final int MAX_NAME = 48;
    /** Independent of frame sampling: bounded initial appearance, never chunk generation. */
    public static final int MODEL_CELLS_PER_TICK = 2048, MODEL_MAX_SCAN_CELLS = 2_000_000;
    public static final int MODEL_MAX_BLOCKS = 65_536, MODEL_MAX_BLOCKS_PER_BODY = 16_384;
    public static final long MODEL_MEMORY_BYTES = 16L * 1024 * 1024, MODEL_TICK_NANOS = 1_000_000;
    /** Must equal ReplayClip.SCOPE_NOTE: the client decoder rejects any other scope string. */
    public static final String SCOPE_NOTE = "客户端已同步载具姿态、初始方块外观及 Projectile 实体轨迹；不含服务端逻辑弹药、地形、烟雾、爆炸、破坏过程和方块实体动画。另存服务器确认的雷达锁定、导弹命中和载具摧毁。";
    public static final String BODY_NOTE = "服务端录制：仅包围盒与姿态，无方块外观";

    private ReplayRecordLimits() {
    }
}
