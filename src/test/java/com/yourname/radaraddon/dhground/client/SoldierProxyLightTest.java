package com.yourname.radaraddon.dhground.client;

import net.minecraft.client.renderer.LightTexture;
import com.yourname.radaraddon.network.SoldierSnapshot;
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

    @Test public void repeatedRemoteSnapshotsDoNotRestartMotionOrLoseFire(){
        var remote=new SoldierProxy(-12);
        var packet=new SoldierSnapshot(new net.minecraft.resources.ResourceLocation("test","field"),
                0,0,0,new int[0],new long[0],new byte[0]);
        remote.update(packet,SoldierSnapshot.pack(0,0,0,0,0),0,0,1);
        for(int tick=0;tick<=20;tick+=5){
            remote.update(packet,SoldierSnapshot.pack(3,0,0,0,tick==10?128:0),0,20+tick,2+tick);
            assertEquals(tick/20.,remote.fraction(20+tick),.0001);
            assertEquals(2+tick,remote.generation);
            if(tick==10)assertTrue(remote.flashing(30));
        }
        var live=new SoldierProxy(12);
        live.update(packet,SoldierSnapshot.pack(3,0,0,0,0),0,0,1);
        assertEquals(1,live.fraction(SoldierSnapshot.INTERVAL),.0001);
    }

    @Test public void sideViewUsesOneCameraRotationBeyondLiveFarPlane(){
        var projection=new org.joml.Matrix4f().perspective((float)Math.toRadians(70),1.6f,.05f,96f);
        var view=new org.joml.Matrix4f().rotationY((float)Math.PI/2);
        var frustum=new org.joml.FrustumIntersection();
        SoldierProxyView.cull(frustum,projection,view);
        for(int distance:new int[]{80,95,150,350,450,512,640}){
            assertTrue(frustum.testSphere(distance,0,0,1.9f));
            assertFalse(frustum.testSphere(-distance,0,0,1.9f));
            assertFalse(frustum.testSphere(0,0,distance,1.9f));
        }
    }

    @Test public void modelsAndSilhouettesShareLightAndDepth() throws IOException {
        String vertex=shader("vsh"),fragment=shader("fsh");
        assertTrue(vertex.contains("FieldPose[gl_InstanceID]"));
        assertTrue(vertex.contains("ivec2 lightCoords = ivec2(local[0].w,local[1].w)"));
        assertTrue(vertex.contains("texelFetch(Sampler2, lightCoords / 16"));
        assertTrue(vertex.contains("fieldDistance = fog_distance("));
        assertTrue(fragment.contains("fieldFog(color, true)"));
        assertTrue(vertex.contains("minecraft_mix_light("));
        assertTrue(vertex.contains("axial = clip.w"));
        assertTrue(fragment.contains("farFxOccluded(axial)"));
        assertTrue(fragment.contains("skin * tint"));
    }

    @Test public void allFieldPassesUseEnvironmentalFog() throws IOException {
        for(String name:new String[]{"soldier_lod","far_fx_tex","far_fx_color"}){
            String base="/assets/radaraddon/shaders/core/"+name;
            String def=resource(base+".json");
            for(String key:new String[]{"FogStart","FogEnd","FogShape","FogColor","RainFog","RainGrade"})
                assertTrue(name+" "+key,def.contains("\""+key+"\""));
            assertTrue(resource(base+".vsh").contains("fog_distance("));
            assertTrue(resource(base+".fsh").contains("fieldFog("));
        }
        String fog=resource("/assets/radaraddon/shaders/include/field_fog.glsl");
        assertTrue(fog.contains("linear_fog("));
        assertTrue(fog.contains("RainFog.a * smoothstep("));
    }

    private static String shader(String ext) throws IOException {
        return resource("/assets/radaraddon/shaders/core/soldier_lod."+ext);
    }
    private static String resource(String path) throws IOException {
        try(var in=SoldierProxyLightTest.class.getResourceAsStream(path)) {
            assertNotNull(in);
            return new String(in.readAllBytes(),StandardCharsets.UTF_8);
        }
    }
}
