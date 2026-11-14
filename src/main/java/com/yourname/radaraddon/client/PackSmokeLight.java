package com.yourname.radaraddon.client;

import net.minecraft.client.renderer.LightTexture;

/**
 * Light value for smoke particles which are full bright without a shader pack.
 * Vanilla draws a full-bright particle with its plain texture colour. A pack lights particles like any
 * surface, and a full-bright light map is then the strongest warm block light plus full sky light: blue,
 * cyan and white smoke turn orange or dim and the smoke glows at night. Under a pack the smoke takes the
 * light of the place it is in, like the smoke types which were never full bright.
 */
public final class PackSmokeLight {
    private static long checked;
    private static boolean pack;

    private PackSmokeLight() {}

    public static int of(int worldLight) {
        return choose(packInUse(), worldLight);
    }

    static int choose(boolean pack, int worldLight) {
        return pack ? worldLight : LightTexture.FULL_BRIGHT;
    }

    /** Asked once per particle per frame; the pack state is re-read four times a second. */
    private static boolean packInUse() {
        long now = System.nanoTime();
        if (checked == 0L || now - checked > 250_000_000L) {
            checked = now == 0L ? 1L : now;
            pack = ShaderPipelineCompat.packInUse();
        }
        return pack;
    }
}
