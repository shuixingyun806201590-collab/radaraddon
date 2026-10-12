package com.yourname.radaraddon.arena;

import net.minecraft.resources.ResourceLocation;

/** 对战大厅常量（单房间 · 投影出战） */
public final class ArenaConfig {

    public static final int TEAM_SIZE = 5;
    public static final int SPEC_SIZE = 3;
    public static final int SEPARATION = 2000;
    public static final int TEAM_SPACING_Z = 80;
    /** 扁平海石层顶约 58、水面约 107；放在水柱中上部，避免戳到海底 */
    public static final int DEPLOY_Y = 90;
    public static final int COUNTDOWN_TICKS = 10 * 20;
    public static final int MATCH_TICKS = 30 * 60 * 20;
    /** 战斗员断线判负宽限（交战中） */
    public static final int DISCONNECT_TICKS = 120 * 20;
    /** 倒计时阶段断线更快判负 */
    public static final int DISCONNECT_COUNTDOWN_TICKS = 5 * 20;
    /** 判负阈值下限/上限/默认（剩余完整度低于该百分比判负） */
    public static final int LOSE_HP_MIN = 10;
    public static final int LOSE_HP_MAX = 50;
    public static final int LOSE_HP_DEFAULT = 50;
    /** 战斗员敌方坐标刷新间隔 */
    public static final int INTEL_REFRESH_TICKS = 5 * 60 * 20;
    /** 战斗员坐标模糊对齐（格） */
    public static final int INTEL_BLUR = 64;
    /** 赛中 HUD 同步间隔 */
    public static final int HUD_SYNC_TICKS = 40;

    /** mod 自带对战海（不依赖玩家数据包） */
    public static final ResourceLocation DIM_PRIMARY = new ResourceLocation("radaraddon", "arena_sea");
    public static final ResourceLocation DIM_FALLBACK = new ResourceLocation("newworld", "publicsea");
    public static final ResourceLocation DIM_FALLBACK2 = new ResourceLocation("newworld", "publicsea_dimension");

    public static final double ARENA_ORIGIN_X = 0;
    public static final double ARENA_ORIGIN_Z = 0;

    /**
     * 对战内 AI 索敌距离（仅 ArenaTeamRegistry 激活时生效）。
     * 需覆盖 SEPARATION，否则开局搜不到对面。
     */
    public static final double AI_ACQUIRE_RANGE = SEPARATION + 1200;
    /** 倒计时 + 开战后短暂静止，减少同队挤出生点互撞 */
    public static final int AI_SPAWN_PROTECT_TICKS = 5 * 20;
    /** 对战海军重选目标冷却（原版有目标时 600） */
    public static final int AI_NAVAL_RETARGET_TICKS = 40;
    public static final int AI_NAVAL_EMPTY_RETARGET_TICKS = 10;
    /** 空舰相对部署点抬高 */
    public static final int AI_AIR_EXTRA_Y = 48;
    public static final int AI_SEA_EXTRA_Y = 8;

    private ArenaConfig() {}
}
