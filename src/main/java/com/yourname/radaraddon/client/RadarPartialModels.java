package com.yourname.radaraddon.client;

import com.jozufozu.flywheel.core.PartialModel;
import net.minecraft.resources.ResourceLocation;

/** 直接引用 TAOV 天线顶盖模型和材质。 */
public final class RadarPartialModels {

    public static final ResourceLocation RADAR_TOP_RL =
            new ResourceLocation("taov_core", "block/partials/radar_top");

    public static final PartialModel RADAR_TOP = new PartialModel(RADAR_TOP_RL);

    public static final ResourceLocation NAVAL_SCREW_LOCK_RL =
            new ResourceLocation("radaraddon", "block/naval_screw_lock");

    public static final PartialModel NAVAL_SCREW_LOCK = new PartialModel(NAVAL_SCREW_LOCK_RL);

    /** EM-1 P2：弹射器梭车（甲板槽里露出的牵引头）与储能飞轮转子，由 art/emals/build.py 生成。 */
    public static final ResourceLocation EMALS_SHUTTLE_RL =
            new ResourceLocation("radaraddon", "block/emals_shuttle");

    public static final PartialModel EMALS_SHUTTLE = new PartialModel(EMALS_SHUTTLE_RL);

    public static final ResourceLocation EMALS_ROTOR_RL =
            new ResourceLocation("radaraddon", "block/emals_rotor");

    public static final PartialModel EMALS_ROTOR = new PartialModel(EMALS_ROTOR_RL);

    private RadarPartialModels() {}

    public static void ensure() {
        // 触达静态字段，保证 PartialModel 在 RegisterAdditional 前登记进 Flywheel
    }
}
