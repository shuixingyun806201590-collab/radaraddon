package com.yourname.radaraddon.blueprint;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

/**
 * 蓝图部署：{@code taov_core:*} 舰船方块 → {@code radaraddon:*} 等价物。
 */
public final class TaovIdRemap {

    private static final Map<String, String> PATH_MAP = new HashMap<>();

    static {
        PATH_MAP.put("player_helm", "player_helm");
        PATH_MAP.put("adventure_floater", "adventure_floater");
        for (String p : new String[]{
                "primary_player_helm_kinetic_portal",
                "economy_player_helm_kinetic_portal",
                "player_helm_kinetic_portal",
                "enhanced_player_helm_kinetic_portal",
                "heavy_player_helm_kinetic_portal",
                "ultimate_player_helm_kinetic_portal",
                "ultra_player_helm_kinetic_portal", // TAOV 旧名 → ultimate
                "player_cannon_controller",
                "airship_player_cannon_controller",
                "player_cannon_controller_kinetic_portal",
                "primary_player_cannon_controller_kinetic_portal"
        }) {
            String mapped = "ultra_player_helm_kinetic_portal".equals(p)
                    ? "ultimate_player_helm_kinetic_portal" : p;
            PATH_MAP.put(p, mapped);
        }
    }

    private TaovIdRemap() {}

    /** 若目标为 radaraddon 等价块则返回新 state（保留朝向等属性尽量 copy）；否则原样。 */
    public static BlockState remap(BlockState state) {
        if (state == null) return state;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (id == null || !"taov_core".equals(id.getNamespace())) return state;
        String mapped = PATH_MAP.get(id.getPath());
        if (mapped == null) return state;
        Block replacement = BuiltInRegistries.BLOCK.get(new ResourceLocation("radaraddon", mapped));
        if (replacement == null || replacement == Blocks.AIR) return state;
        BlockState out = replacement.defaultBlockState();
        // 拷贝共有属性（facing 等）
        for (var prop : state.getProperties()) {
            if (out.hasProperty(prop)) {
                out = copyProp(state, out, prop);
            }
        }
        return out;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState copyProp(BlockState from, BlockState to, net.minecraft.world.level.block.state.properties.Property prop) {
        Comparable v = from.getValue(prop);
        if (prop.getPossibleValues().contains(v) && to.getValue(prop) != null) {
            try {
                return to.setValue(prop, v);
            } catch (Exception ignored) {}
        }
        return to;
    }
}
