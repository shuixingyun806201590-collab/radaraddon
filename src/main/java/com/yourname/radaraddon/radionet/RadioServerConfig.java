package com.yourname.radaraddon.radionet;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 战术电台 / 场外支援的服务器开关（{@code serverconfig/radaraddon-radio-server.toml}，每个存档一份）。
 * 只有 spec，不引用 Minecraft 类型；在 {@code RadarAddonMod} 注册为 SERVER 配置。PL-014 D3（用户 11-05）。
 */
public final class RadioServerConfig {
    public static final String FILE = "radaraddon-radio-server.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue MILU_ALLOW_GRIEF;
    public static final ForgeConfigSpec.BooleanValue SUPPORT_PVP;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("miluStrike");
        MILU_ALLOW_GRIEF = b.comment("Allow players to order Milu off-map support that breaks blocks."
                        + " When false every order is downgraded to no-grief (only the Milu rounds themselves are"
                        + " exempt from block damage; other weapons are never protected).")
                .define("allowGrief", true);
        b.pop();
        b.push("airSupport");
        SUPPORT_PVP = b.comment("PL-014 R6 E5: player-summoned support aircraft may also attack non-friendly player vehicles"
                        + " (default: AI only). Players on foot are never targeted.")
                .define("pvp", false);
        b.pop();
        SPEC = b.build();
    }

    private RadioServerConfig() {}

    /** 默认关（只打 AI）；配置未加载时按默认。 */
    public static boolean supportPvp() {
        try {
            return SUPPORT_PVP.get();
        } catch (IllegalStateException notLoaded) {
            return false;
        }
    }

    /** 默认允许；配置未加载（启动早期、离线测试）时按默认。 */
    public static boolean miluAllowGrief() {
        try {
            return MILU_ALLOW_GRIEF.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }
}
