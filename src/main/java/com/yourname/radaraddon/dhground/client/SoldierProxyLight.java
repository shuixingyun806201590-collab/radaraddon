package com.yourname.radaraddon.dhground.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;

/** Match the live eye sample. Outside streamed chunks the open sky still uses the current lightmap. */
final class SoldierProxyLight {
    private SoldierProxyLight() {}

    static double eye(int stance) {
        return stance==2?.56:stance==1?1.32:1.95f*.85f;
    }

    static int sample(ClientLevel world,BlockPos eye) {
        return world.getChunkSource().hasChunk(eye.getX()>>4,eye.getZ()>>4) ? LevelRenderer.getLightColor(world,eye)
                : outside(world.dimensionType().hasSkyLight());
    }

    static int outside(boolean sky) {
        return LightTexture.pack(0,sky?15:0);
    }
}
