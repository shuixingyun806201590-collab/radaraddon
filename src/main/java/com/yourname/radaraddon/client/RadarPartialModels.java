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

    /** EM-1：弹射器梭车（甲板槽里露出的牵引头），由 art/emals/build.py 生成。 */
    public static final ResourceLocation EMALS_SHUTTLE_RL =
            new ResourceLocation("radaraddon", "block/emals_shuttle");

    public static final PartialModel EMALS_SHUTTLE = new PartialModel(EMALS_SHUTTLE_RL);

    /** AG-1：尾钩钩臂（1 m 一段，臂长几米画几段）与钩头，由 art/arrest/build.py 生成。 */
    public static final ResourceLocation TAILHOOK_ROOT_RL =
            new ResourceLocation("radaraddon", "block/tailhook_root");

    public static final PartialModel TAILHOOK_ROOT = new PartialModel(TAILHOOK_ROOT_RL);

    public static final ResourceLocation TAILHOOK_ARM_RL =
            new ResourceLocation("radaraddon", "block/tailhook_arm");

    public static final PartialModel TAILHOOK_ARM = new PartialModel(TAILHOOK_ARM_RL);

    public static final ResourceLocation TAILHOOK_HEAD_RL =
            new ResourceLocation("radaraddon", "block/tailhook_head");

    public static final PartialModel TAILHOOK_HEAD = new PartialModel(TAILHOOK_HEAD_RL);

    private RadarPartialModels() {}

    public static void ensure() {
        // 触达静态字段，保证 PartialModel 在 RegisterAdditional 前登记进 Flywheel
    }
}
