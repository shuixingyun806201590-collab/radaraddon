package com.yourname.radaraddon.client.observer.replay;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reads only existing Copycat material getters. Never serializes a BE or touches inventory/level/tick. */
public final class ReplayAppearanceCapture {
    private static boolean warned;
    private ReplayAppearanceCapture() {}

    public static boolean isCopycat(BlockState state) {
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id != null && (id.getNamespace().equals("copycats") || id.getNamespace().equals("copyfoxies")
                || (id.getNamespace().equals("create") && id.getPath().contains("copycat")));
    }

    public static Map<String, String> capture(BlockState state, BlockEntity existing) {
        if (existing == null || !isCopycat(state)) return Map.of();
        Map<String, String> result = new LinkedHashMap<>();
        try {
            // Copycats 2.2.1 and Copyfoxies 1.4.6 share this exact multi-state API.
            Method storageGetter = getter(existing, "getMaterialItemStorage");
            if (storageGetter != null) {
                Object storage = storageGetter.invoke(existing);
                Method mapGetter = storage == null ? null : getter(storage, "getMaterialMap");
                Object raw = mapGetter == null ? null : mapGetter.invoke(storage);
                if (raw instanceof Map<?, ?> materials) {
                    int visited = 0;
                    for (var part : materials.entrySet()) {
                        if (++visited > ReplayLimits.MAX_MATERIALS_PER_BLOCK) break;
                        if (part.getKey() instanceof String key && part.getValue() instanceof BlockState material)
                            add(result, key, material);
                    }
                }
            } else {
                // Create/Copycats single-material shell.
                Method materialGetter = getter(existing, "getMaterial");
                Object raw = materialGetter == null ? null : materialGetter.invoke(existing);
                if (raw instanceof BlockState material) add(result, "material", material);
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            if (!warned) { warned = true; RadarAddonMod.LOGGER.warn("[ObserverReplay] copycat material capture unavailable", failure); }
        }
        return result.isEmpty() ? Map.of() : Map.copyOf(result);
    }

    private static Method getter(Object receiver, String name) {
        try { return receiver.getClass().getMethod(name); }
        catch (NoSuchMethodException ignored) { return null; }
    }

    private static void add(Map<String, String> out, String key, BlockState state) {
        if (key == null || key.isEmpty() || !key.matches("[a-zA-Z0-9_.:/-]+") || state.isAir()
                || key.getBytes(StandardCharsets.UTF_8).length > ReplayLimits.MAX_MATERIAL_KEY_BYTES) return;
        String encoded = NbtUtils.writeBlockState(state).toString();
        if (encoded.getBytes(StandardCharsets.UTF_8).length <= ReplayLimits.MAX_MATERIAL_STATE_BYTES)
            out.put(key, encoded);
    }

    public static long retainedBytes(Map<String, String> materials) {
        long bytes = materials.isEmpty() ? 0 : 80;
        for (var entry : materials.entrySet()) bytes += 96L + 4L * (entry.getKey().length() + entry.getValue().length());
        return bytes;
    }
}
