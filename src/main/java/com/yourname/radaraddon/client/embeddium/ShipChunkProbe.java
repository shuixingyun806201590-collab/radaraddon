package com.yourname.radaraddon.client.embeddium;

import net.minecraft.world.level.Level;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

/** Embeddium 面剔除：船坞 chunk 判定（不可放在 mixin.* 包内，否则会 IllegalClassLoadError）。 */
public final class ShipChunkProbe {
    private ShipChunkProbe() {}

    public static boolean isShipRelatedChunk(Level level, int chunkX, int chunkZ) {
        if (level == null) return false;
        try {
            return VSGameUtilsKt.isChunkInShipyard(level, chunkX, chunkZ);
        } catch (Throwable t) {
            return false;
        }
    }
}
