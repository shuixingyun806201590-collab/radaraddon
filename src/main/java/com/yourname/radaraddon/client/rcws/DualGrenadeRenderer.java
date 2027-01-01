package com.yourname.radaraddon.client.rcws;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.client.WorldRenderState;
import com.yourname.radaraddon.rcws.RcwsBallistics;
import java.util.List;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/** Short local geometry only. Local +Z follows the same segment as the simulated round. */
final class DualGrenadeRenderer {
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("dual-grenade", 16384);
    private static final float[] C = {1,.7071f,0,-.7071f,-1,-.7071f,0,.7071f,1};
    private static final float[] S = {0,.7071f,1,.7071f,0,-.7071f,-1,-.7071f,0};

    private DualGrenadeRenderer() {}

    static void draw(RenderLevelStageEvent event, List<RcwsTrace> rounds, Vec3 eye) {
        if (!MESH.tryEnter()) return;
        try (WorldRenderState ignored = new WorldRenderState(false)) {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            var out = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            PoseStack pose = event.getPoseStack();
            for (RcwsTrace t : rounds) {
                if (t.spec != RcwsBallistics.DUAL_GL) continue;
                var v = RcwsBallistics.stepVel(t.vel, t.spec);
                double speed = Math.sqrt(v.x()*v.x() + v.y()*v.y() + v.z()*v.z());
                if (!(speed > 1e-6)) continue;
                double dt = event.getPartialTick() / 20.0;
                pose.pushPose();
                try {
                    pose.translate(t.pos.x()-eye.x+v.x()*dt, t.pos.y()-eye.y+v.y()*dt, t.pos.z()-eye.z+v.z()*dt);
                    pose.mulPose(new Quaternionf().rotationTo(0, 0, 1,
                            (float)(v.x()/speed), (float)(v.y()/speed), (float)(v.z()/speed)));
                    Matrix4f m = pose.last().pose();
                    band(out,m,-.100f,0,-.100f,.035f,0xc68e45);
                    band(out,m,-.100f,.035f,-.058f,.035f,0xd3a256);
                    band(out,m,-.058f,.035f,.051f,.035f,0x545f38);
                    band(out,m,.051f,.035f,.087f,.023f,0x424934);
                    band(out,m,.087f,.023f,.100f,0,0x31362b);
                } finally {
                    pose.popPose();
                }
            }
            MESH.drawIfBuilding();
            RenderSystem.depthMask(false);
            var wisps = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (RcwsTrace t : rounds) {
                if (t.spec != RcwsBallistics.DUAL_GL) continue;
                var v = RcwsBallistics.stepVel(t.vel, t.spec);
                double dt = event.getPartialTick() / 20.0;
                Vec3 a = new Vec3(t.pos.x()-eye.x+v.x()*dt, t.pos.y()-eye.y+v.y()*dt, t.pos.z()-eye.z+v.z()*dt);
                Vec3 back = new Vec3(v.x(),v.y(),v.z()).normalize().scale(-1);
                Vec3 side = back.cross(a).normalize().scale(.013);
                Vec3 start = a.add(back.scale(.1)), end = a.add(back.scale(.34));
                Matrix4f m = pose.last().pose();
                haze(wisps,m,start.subtract(side),44);
                haze(wisps,m,start.add(side),44);
                haze(wisps,m,end.add(side.scale(.35)),0);
                haze(wisps,m,end.subtract(side.scale(.35)),0);
            }
            MESH.drawIfBuilding();
        } finally {
            MESH.discardQuiet();
            MESH.exit();
        }
    }

    private static void haze(VertexConsumer out, Matrix4f m, Vec3 v, int alpha) {
        out.vertex(m,(float)v.x,(float)v.y,(float)v.z).color(171,168,158,alpha).endVertex();
    }

    private static void band(VertexConsumer out, Matrix4f m, float z, float r, float end, float radius, int color) {
        for (int i=0; i<8; i++) {
            float shade = .84f + .16f * S[i];
            int red = (int)((color >> 16)*shade), green = (int)(((color >> 8)&255)*shade), blue = (int)((color&255)*shade);
            out.vertex(m,r*C[i],r*S[i],z).color(red,green,blue,255).endVertex();
            out.vertex(m,r*C[i+1],r*S[i+1],z).color(red,green,blue,255).endVertex();
            out.vertex(m,radius*C[i+1],radius*S[i+1],end).color(red,green,blue,255).endVertex();
            out.vertex(m,radius*C[i],radius*S[i],end).color(red,green,blue,255).endVertex();
        }
    }
}
