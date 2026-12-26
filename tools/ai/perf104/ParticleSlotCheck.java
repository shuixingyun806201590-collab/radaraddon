package com.yourname.radaraddon.client.perf;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

public final class ParticleSlotCheck {
    public static void main(String[] args) throws Exception {
        var select = LargeQuadDraw.class.getDeclaredMethod("slot", VertexFormat.class);
        select.setAccessible(true);
        int particle = (int)select.invoke(null, DefaultVertexFormat.PARTICLE);
        int other = (int)select.invoke(null, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
        assert DefaultVertexFormat.PARTICLE.getVertexSize() == 28;
        assert DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP.getVertexSize() == 28;
        assert !DefaultVertexFormat.PARTICLE.getElements().equals(DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP.getElements());
        boolean small = !Boolean.getBoolean("radaraddon.disableSmallQuadStream");
        assert particle == (small && !Boolean.getBoolean("radaraddon.disableParticleStream") ? 13 : -1);
        assert other == (small ? 4 : -1);
        System.out.println("PASS independent slots and fallback particle=" + particle + " other=" + other);
    }
}
