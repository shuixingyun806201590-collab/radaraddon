package com.yourname.radaraddon.dhground.client;

import net.minecraft.client.renderer.LightTexture;
import org.junit.Test;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class SoldierProxyLightTest {
    // Neutral outdoor lightmap before gamma, no lightning or night vision.
    private static double sky(int light,double daylight) {
        double s=LightTexture.sky(light)/15.0;
        return s/(4-3*s)*(.95*daylight+.05);
    }

    @Test public void sameOutdoorTexelOnBothSidesOfHandoff() {
        int proxy=SoldierProxyLight.outside(true);
        assertEquals(0,LightTexture.block(proxy));
        assertEquals(0,SoldierProxyLight.outside(false));
        int live=LightTexture.pack(0,15);
        double noon=sky(proxy,1),dusk=sky(proxy,.52),night=sky(proxy,.2);
        assertTrue(dusk<noon*.65 && night<dusk*.55);
        for(int i=0;i<=100;i++)assertEquals(sky(live,i*.01),sky(proxy,i*.01),1e-6);
        assertTrue(SoldierProxyLight.eye(0)>SoldierProxyLight.eye(1));
        assertTrue(SoldierProxyLight.eye(1)>SoldierProxyLight.eye(2));
    }

    @Test public void modelsAndSilhouettesShareLightAndDepth() throws IOException {
        String vertex=shader("vsh"),fragment=shader("fsh");
        assertTrue(vertex.contains("texelFetch(Sampler2, (batch ? UV2 : OutsideLight) / 16"));
        assertTrue(vertex.contains("minecraft_mix_light("));
        assertTrue(vertex.contains("axial = clip.w"));
        assertTrue(fragment.contains("farFxOccluded(axial)"));
        assertTrue(fragment.contains("skin * tint"));
    }

    private static String shader(String ext) throws IOException {
        try(var in=SoldierProxyLightTest.class.getResourceAsStream("/assets/radaraddon/shaders/core/soldier_lod."+ext)) {
            assertNotNull(in);
            return new String(in.readAllBytes(),StandardCharsets.UTF_8);
        }
    }
}
