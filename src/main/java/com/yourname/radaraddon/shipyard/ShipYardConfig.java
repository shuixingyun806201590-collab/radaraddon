package com.yourname.radaraddon.shipyard;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** 玩家船坞 / 市场常量 */
public final class ShipYardConfig {

    public static final int MAX_GROUP_MEMBERS = 4; // 含主人
    public static final int MAX_VAULT_SLOTS = 4;
    /** 单人保管库最少槽位（绑定入库） */
    public static final int PERSONAL_VAULT_SLOTS = 2;
    /** 世界上同时绑定的船（认领/出库占用） */
    public static final int MAX_BOUND_SHIPS = 2;
    public static final int MAX_MARKET_LISTINGS = 3;
    public static final int MIN_PRICE = 1;
    /**
     * 标价上限（用户 10-19：20000 太低，取消限制）。只保留 int 安全范围；超过背包能装的支票（约 2.3 万）时，
     * 购买先扣船坞货款余额（{@link ChequeCurrency#pay}）。
     */
    public static final int MAX_PRICE = 1_000_000_000;
    public static final int MARKET_RECYCLE_PRICE = 64; // cheque 点数
    public static final int DEPLOY_HEIGHT = 30;
    /**
     * Soft advisory only — shipyard capture no longer hard-fails on size.
     * Kept for UI copy / aircraft-bay messaging compatibility.
     */
    public static final int MAX_BLOCKS = Integer.MAX_VALUE / 4;

    public static final long STORE_COOLDOWN_MS = 0;
    public static final long RETRIEVE_COOLDOWN_MS = TimeUnit.MINUTES.toMillis(10);
    public static final long UNCLAIMED_WORLD_MS = TimeUnit.DAYS.toMillis(1);   // 世上无人认领 1 天
    public static final long OWNER_OFFLINE_MS = TimeUnit.DAYS.toMillis(7);    // 主人 7 天未上线
    public static final long MARKET_EXPIRE_MS = TimeUnit.DAYS.toMillis(3);    // 上架 3 天未售
    public static final long UNCLAIMED_KEEP_MS = TimeUnit.DAYS.toMillis(14);  // 无人认领保留 14 天
    /** 飞机库坞为附近 VS 船申请的回收豁免时长 */
    public static final long BAY_PROTECT_MS = TimeUnit.HOURS.toMillis(48);
    /** 到期时结构附近有玩家则延期的距离（格） */
    public static final double UNCLAIMED_NEAR_PLAYER_BLOCKS = 100.0;
    /** 无主船只能由现场玩家认领；仅限制认领，不限制已拥有船的远程入库。 */
    public static final double CLAIM_MAX_HORIZONTAL_BLOCKS = 128.0;

    /** 船名最大长度（保管/世界 slug） */
    public static final int MAX_SHIP_NAME = 32;

    public static final String CHEQUE_ID = "taov_core:emerald_cheque";
    public static final String CHEQUE_STACK_ID = "taov_core:emerald_cheque_stack";
    /** 1 stack = 9 cheque */
    public static final int STACK_TO_CHEQUE = 9;

    public static final int INSURE_MIN_PRICE = 500;
    public static final int INSURE_MAX_PRICE = 2000;
    public static final int INSURE_CLAIMS = 1;
    public static final long INSURE_DURATION_MS = TimeUnit.DAYS.toMillis(2);
    /** 自己人亲手拆走超过船体方块数这一比例，理赔一律拒（防"外人打一点、自己拆空"）。 */
    public static final double INSURE_MAX_SELF_SALVAGE = 0.10;
    /** 外人打碎的方块至少占船体方块数这一比例，才算"被其他玩家击毁"。 */
    public static final double INSURE_MIN_OUTSIDER_FRACTION = 0.30;

    private ShipYardConfig() {}

    /** 保费：500 + 块数/4，封顶 2000。 */
    public static int insurePrice(int blockCount) {
        int n = Math.max(0, blockCount);
        int raw = INSURE_MIN_PRICE + n / 4;
        if (raw < INSURE_MIN_PRICE) return INSURE_MIN_PRICE;
        return Math.min(INSURE_MAX_PRICE, raw);
    }

    public static int slotCap(int memberCount) {
        return Math.min(ShipYardConfig.MAX_VAULT_SLOTS,
                Math.max(ShipYardConfig.PERSONAL_VAULT_SLOTS, memberCount));
    }

    public static final int MAX_BUREAU_SHIPS = 16;
    public static final int MAX_PREREQ = 4;
    public static final int MAX_BUREAU_NAME = 24;
    public static final int MAX_TAGLINE = 48;
    public static final int MAX_INTRO = 400;
    public static final int MAX_MANUAL = 400;
    public static final int MAX_CONCURRENT_ORDERS = 4;
    public static final long MIN_BUILD_CD_MS = 15_000L;
    public static final long MAX_BUILD_CD_MS = TimeUnit.MINUTES.toMillis(15);

    public static long defaultBuildCdMs(int blocks) {
        long ms = 30_000L + Math.max(0L, blocks) * 80L;
        if (ms < MIN_BUILD_CD_MS) return MIN_BUILD_CD_MS;
        return Math.min(MAX_BUILD_CD_MS, ms);
    }

    public static long clampBuildCdMs(long ms) {
        if (ms <= 0) return 0;
        if (ms < MIN_BUILD_CD_MS) return MIN_BUILD_CD_MS;
        return Math.min(MAX_BUILD_CD_MS, ms);
    }
}
