package com.yourname.radaraddon.client.armortest;

/**
 * 装甲测试弹种（CBC / CBCMS datapack 数值镜像）。
 */
public record ArmorShellSpec(
        String id,
        String displayName,
        String source,
        float penetration,
        float toughness,
        float durabilityMass,
        float deflection,
        float explosivePower,
        double gravity,
        double drag
) {
    public boolean hasExplosive() {
        return explosivePower > 0.01f;
    }
}
