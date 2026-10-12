package com.yourname.radaraddon.magazine;

/**
 * 弹药库常量。
 * <p>
 * 硬性约定：所有存取必须保留 ItemStack 完整 NBT
 * （引信、发射药 Power、炮弹内部数据等），禁止拆成「类型+数量」丢 tag。
 * <p>
 * M1：同舰自动装填见 {@link MagazineAutoFeed} / {@link MagazineReloadMath}。
 */
public final class MagazineConfig {

    private MagazineConfig() {}

    /** 一座弹药区最多这么多个方块。不要求形状。 */
    public static final int MAX_ZONE_BLOCKS = 40;

    /** 兼容旧外接盒检查。 */
    public static final int MAX_SIZE_A = 40;
    public static final int MAX_SIZE_B = 40;
    public static final int MAX_SIZE_C = 40;

    /** 逻辑槽位数 */
    public static final int SLOT_COUNT = 8;

    /** 每格体积给每槽的堆叠 */
    public static final int STACK_PER_BLOCK = 32;

    /** 单槽堆叠硬顶 */
    public static final int MAX_STACK_PER_SLOT = 1024;

    /** 热量满刻度。旧档 Hp 字段不再当血量。 */
    public static final int HEAT_MAX = 100;

    /** 有弹且热量到此值开始引信 */
    public static final int HEAT_FUSE = 80;

    /** 浇灭后低于此值取消引信 */
    public static final int HEAT_VENT_CANCEL = 60;

    /** 炮弹直击一次叠加的热量 */
    public static final int HEAT_PROJECTILE = 35;

    /** 着火时每 10 tick 叠加 */
    public static final int HEAT_FIRE_STEP = 8;

    /** 旁边一座殉爆传过来的热量 */
    public static final int HEAT_CHAIN = 50;

    /** 引信长度（tick） */
    public static final int FUSE_TICKS = 100;

    /** 同舰/同地供弹半径（造船或世界格） */
    public static final int FEED_RADIUS = 32;

    /** 每座库每 tick 最多供弹次数 */
    public static final int FEED_ATTEMPTS_PER_TICK = 2;

    /** 同一门炮两次供弹间隔 */
    public static final int FEED_COOLDOWN_TICKS = 15;

    /** 连锁热量的水平距离 */
    public static final int CHAIN_RANGE = 6;

    /** 每格血量 */
    public static final int HP_PER_BLOCK = 40;

    public static final int FUSE_AFTER_ROLL = 40;
    public static final int REPAIR_STEP_TICKS = 200;
    public static final String OVER_CAP_NOTE = "超过 40 格，未并入旁边的弹药区";

    /** 体积≥此值：大库演出（核弹粒子/闪光，无抽象 nukesmoke 柱） */
    public static final int COOKOFF_LARGE_VOLUME = 27;

    /** 体积≥此值且小于 LARGE：中等（2×2×2=8）；更小则用迷你爆炸 */
    public static final int COOKOFF_MEDIUM_VOLUME = 8;

    /** 引信倒计时，与 {@link #FUSE_TICKS} 相同，供界面读取 */
    public static final int COOKOFF_DELAY_TICKS = FUSE_TICKS;

    /**
     * 殉爆对周围方块走 CBC 机炮同一套 {@code PartialBlockDamageManager}（裂纹耐久，打满才碎）。
     * 半径 = 结构外接球 + BASE + cbrt(volume)*CBRT，再封顶。
     */
    public static final double COOKOFF_PARTIAL_RADIUS_BASE = 3.25;
    public static final double COOKOFF_PARTIAL_RADIUS_CBRT = 1.85;
    public static final double COOKOFF_PARTIAL_RADIUS_MAX = 22.0;
    /** 每拍加到爆心的 CBC partial 点数（打满 10×toughness 才碎） */
    public static final float COOKOFF_PARTIAL_ADDED_BASE = 20f;
    public static final float COOKOFF_PARTIAL_ADDED_CBRT = 12f;
    public static final float COOKOFF_PARTIAL_ADDED_MAX = 86f;
    /** 六向探墙：多少向打到实心算封闭舱 */
    public static final int COOKOFF_ENCLOSED_MIN_FACES = 5;
    public static final int COOKOFF_ENCLOSED_PROBE_MAX = 12;

    /** 爆炸波及弹药库时的基础伤害 */
    public static final int EXPLOSION_BASE_DAMAGE = 25;

    /** 航母从弹药库抽弹间隔 */
    public static final int CARRIER_SUPPLY_INTERVAL = 40;

    /** SIDE 损伤图尺寸 */
    public static final int SIDE_W = 32;
    public static final int SIDE_H = 24;

    public static int maxVolume() {
        return MAX_ZONE_BLOCKS;
    }

    /** 按体积算每槽堆叠上限；NBT 仍在 ItemStack 上 */
    public static int stackLimitForVolume(int volume) {
        int v = Math.max(1, volume);
        return Math.min(MAX_STACK_PER_SLOT, v * STACK_PER_BLOCK);
    }

    /** 爆炸伤害点数折成热量，单次封顶，避免一发把空库点爆 */
    public static int heatFromDamage(int amount) {
        if (amount <= 0) return 0;
        return Math.min(40, Math.max(8, amount / 2));
    }

    public static boolean fitsAabb(int dx, int dy, int dz) {
        int[] s = {dx, dy, dz};
        java.util.Arrays.sort(s);
        // 排序后三边分别不超过 8,8,15（任意朝向）
        return s[0] <= MAX_SIZE_B && s[1] <= MAX_SIZE_B && s[2] <= MAX_SIZE_A;
    }
}
