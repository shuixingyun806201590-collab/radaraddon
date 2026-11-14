package com.yourname.radaraddon.client;

import net.minecraft.client.renderer.LightTexture;

/** Full-bright smoke keeps full bright without a pack and takes the light of its position under one. */
public final class SmokeLightHarness {
    public static void main(String[] args) {
        boolean pack = Boolean.parseBoolean(args[0]);
        ShaderPipelineCompat.active = pack;
        int cave = LightTexture.pack(0, 0), torch = LightTexture.pack(14, 0), noon = LightTexture.pack(0, 15);
        for (int world : new int[]{cave, torch, noon, LightTexture.FULL_BRIGHT}) {
            int got = PackSmokeLight.of(world);
            int want = pack ? world : LightTexture.FULL_BRIGHT;
            if (got != want) throw new AssertionError("pack " + pack + ": world light " + Integer.toHexString(world)
                    + " gave " + Integer.toHexString(got));
        }
        if (PackSmokeLight.choose(false, cave) != 15728880) throw new AssertionError("native value must stay 15728880");
        System.out.println("PASS smoke light, pack " + pack + ": " + (pack ? "follows the position" : "full bright 15728880"));
    }
}
