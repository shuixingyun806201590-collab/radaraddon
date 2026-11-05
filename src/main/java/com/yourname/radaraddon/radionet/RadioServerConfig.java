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

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("miluStrike");
        MILU_ALLOW_GRIEF = b.comment("Allow players to order Milu off-map support that breaks blocks."
                        + " When false every order is downgraded to no-grief (only the Milu rounds themselves are"
                        + " exempt from block damage; other weapons are never protected).")
                .define("allowGrief", true);
        b.pop();
        SPEC = b.build();
    }

    private RadioServerConfig() {}

    /** 默认允许；配置未加载（启动早期、离线测试）时按默认。 */
    public static boolean miluAllowGrief() {
        try {
            return MILU_ALLOW_GRIEF.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }
}
