package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 场外支援菜单表。不含核弹。按整轮计价，导弹与航弹每轮一发。
 */
public final class MiluStrikeCatalog {

    public static final byte KIND_MORTAR = 0;
    public static final byte KIND_BOMB = 1;
    public static final byte KIND_MISSILE = 2;
    public static final byte KIND_ROCKET = 3;
    public static final byte KIND_CANNON = 4;

    public static final byte AMMO_CRUISE = 26;
    public static final byte AMMO_BALLISTIC = 27;
    public static final byte AMMO_CBC_HE = 40;
    public static final byte AMMO_NAVAL_HE = 41;

    public static final int MAX_VOLLEYS = 6;
    public static final int AMMO_PER_PAGE = 6;

    public static final byte SCATTER_NONE = 0;
    public static final byte SCATTER_SMALL = 1;
    public static final byte SCATTER_MED = 2;
    public static final byte SCATTER_LARGE = 3;
    public static final byte SCATTER_HUGE = 4;
    public static final byte SCATTER_MAX = 4;

    private static final List<MiluStrikeAmmo> ALL = List.of(
            ammo((byte) 1, KIND_MORTAR, "爆破", 200, false, MianbaosModernwarfareModEntities.MORTARTANSHE),
            ammo((byte) 2, KIND_MORTAR, "燃烧", 300, false, MianbaosModernwarfareModEntities.MORTARFIRETANSHE),
            ammo((byte) 3, KIND_MORTAR, "毒气", 300, false, MianbaosModernwarfareModEntities.MORTARGASTANSHE),
            ammo((byte) 4, KIND_MORTAR, "烟雾", 150, false, MianbaosModernwarfareModEntities.MORTARSMOKETANSHE),
            ammo((byte) 5, KIND_MORTAR, "空爆", 300, false, MianbaosModernwarfareModEntities.MORTARAIRBURSTTANSHE),
            ammo((byte) 6, KIND_MORTAR, "激光制导", 400, true, MianbaosModernwarfareModEntities.MORTARLASERGUIDEDTANSHE),

            ammo((byte) 10, KIND_BOMB, "小航弹", 450, false, MianbaosModernwarfareModEntities.LITTLEBOMB),
            ammo((byte) 11, KIND_BOMB, "航弹", 550, false, MianbaosModernwarfareModEntities.BOMBTANSHE),
            ammo((byte) 12, KIND_BOMB, "中航弹", 700, false, MianbaosModernwarfareModEntities.MEDIUM_BOMBTANSHE),
            ammo((byte) 13, KIND_BOMB, "燃烧航弹", 900, false, MianbaosModernwarfareModEntities.FIRE_BOMBTANSHE),
            ammo((byte) 14, KIND_BOMB, "集束航弹", 1100, false, MianbaosModernwarfareModEntities.CLUSTERBOMBTANSHE),
            ammo((byte) 15, KIND_BOMB, "JDAM-1", 1200, true, MianbaosModernwarfareModEntities.JDAM_1TANSHE),
            ammo((byte) 16, KIND_BOMB, "JDAM-2", 1200, true, MianbaosModernwarfareModEntities.JDAM_2_TANSHE),
            ammo((byte) 17, KIND_BOMB, "滑翔弹", 1200, true, MianbaosModernwarfareModEntities.GLIDEBOMBTANSHE),
            ammo((byte) 18, KIND_BOMB, "钻地弹", 1500, true, MianbaosModernwarfareModEntities.EARTHPENETRATORBOMBTANSHE),
            ammo((byte) 19, KIND_BOMB, "高抗航弹", 800, false, MianbaosModernwarfareModEntities.HIGHRESISTANCEBOMBTANSHE),

            ammo((byte) 20, KIND_MISSILE, "激光导弹", 800, true, MianbaosModernwarfareModEntities.MISSILETANSHE),
            ammo((byte) 21, KIND_MISSILE, "中距导弹", 1200, false, MianbaosModernwarfareModEntities.MISSILE_2TANSHE),
            ammo((byte) 22, KIND_MISSILE, "AGM-1", 800, false, MianbaosModernwarfareModEntities.AGM_1TANSHE),
            ammo((byte) 23, KIND_MISSILE, "AGM-2", 1200, false, MianbaosModernwarfareModEntities.AGM_2TANSHE),
            ammo((byte) 24, KIND_MISSILE, "AGM-3", 1600, false, MianbaosModernwarfareModEntities.AGM_3TANSHE),
            ammo((byte) 25, KIND_MISSILE, "AGM-4", 2000, false, MianbaosModernwarfareModEntities.AGM_4TANSHE),
            ammo((byte) 26, KIND_MISSILE, "巡航导弹", 5000, false, MianbaosModernwarfareModEntities.CRUISEMISSILETANSHE),
            ammo((byte) 27, KIND_MISSILE, "弹道导弹", 3500, false, MianbaosModernwarfareModEntities.GROUNDMISSILETANSHE),

            ammo((byte) 30, KIND_ROCKET, "爆破火箭", 300, false, MianbaosModernwarfareModEntities.FARROCKETEXPLOSIONTANSHE),
            ammo((byte) 31, KIND_ROCKET, "燃烧火箭", 450, false, MianbaosModernwarfareModEntities.FARROCKETFIRETANSHE),
            ammo((byte) 32, KIND_ROCKET, "白磷火箭", 600, false, MianbaosModernwarfareModEntities.FARROCKETWPTANSHE),
            ammo((byte) 33, KIND_ROCKET, "集束火箭", 800, false, MianbaosModernwarfareModEntities.FARROCKETCLUSTERTANSHE),
            ammo((byte) 34, KIND_ROCKET, "激光火箭", 900, true, MianbaosModernwarfareModEntities.FARROCKETLASERGUIDEDTANSHE),

            ammo((byte) 40, KIND_CANNON, "HE榴弹", 450, false, MiluStrikeCannon::cbcHe),
            ammo((byte) 41, KIND_CANNON, "大口径HE", 700, false,
                    com.yourname.radaraddon.RadarAddonMod.NAVAL_HE_SHELL_ENTITY)
    );

    private static MiluStrikeAmmo ammo(byte id, byte kind, String zh, int cost, boolean laser,
                                      java.util.function.Supplier<? extends net.minecraft.world.entity.EntityType<?>> type) {
        return new MiluStrikeAmmo(id, kind, zh, cost, laser, type);
    }

    private MiluStrikeCatalog() {}

    public static String kindZh(byte kind) {
        return switch (kind) {
            case KIND_MORTAR -> "迫击炮弹幕";
            case KIND_BOMB -> "航弹";
            case KIND_MISSILE -> "导弹";
            case KIND_ROCKET -> "火箭弹";
            case KIND_CANNON -> "火炮";
            default -> "支援";
        };
    }

    public static int roundsPerVolley(byte kind) {
        return kind == KIND_MORTAR || kind == KIND_ROCKET || kind == KIND_CANNON ? 5 : 1;
    }

    /** 弹道导弹 / 巡航导弹才播导弹齐射音；其余导弹静音。 */
    public static boolean missileLaunchSound(byte ammoId) {
        return ammoId == AMMO_CRUISE || ammoId == AMMO_BALLISTIC;
    }

    public static List<MiluStrikeAmmo> ofKind(byte kind) {
        List<MiluStrikeAmmo> out = new ArrayList<>();
        for (MiluStrikeAmmo a : ALL) {
            if (a.kind == kind) out.add(a);
        }
        return out;
    }

    @Nullable
    public static MiluStrikeAmmo byId(byte id) {
        for (MiluStrikeAmmo a : ALL) {
            if (a.id == id) return a;
        }
        return null;
    }

    public static int costPerVolley(MiluStrikeAmmo ammo) {
        return ammo == null ? 0 : ammo.cost;
    }

    public static byte clampScatter(byte id) {
        if (id < SCATTER_NONE || id > SCATTER_MAX) return SCATTER_MED;
        return id;
    }

    public static int scatterMeters(byte id) {
        return switch (clampScatter(id)) {
            case SCATTER_NONE -> 0;
            case SCATTER_SMALL -> 12;
            case SCATTER_LARGE -> 48;
            case SCATTER_HUGE -> 80;
            default -> 28;
        };
    }

    public static String scatterZh(byte id) {
        int m = scatterMeters(id);
        return switch (clampScatter(id)) {
            case SCATTER_NONE -> "无散布（打一点）";
            case SCATTER_SMALL -> "小散布 " + m + "格";
            case SCATTER_LARGE -> "大散布 " + m + "格";
            case SCATTER_HUGE -> "超大散布 " + m + "格";
            default -> "中散布 " + m + "格";
        };
    }
}
