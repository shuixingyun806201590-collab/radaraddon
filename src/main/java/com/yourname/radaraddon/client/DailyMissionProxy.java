package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.company.MissionContact;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.network.MissionContactPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import java.util.List;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class DailyMissionProxy {
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final ImmediateMeshGuard MESH = new ImmediateMeshGuard("mission-proxies", 65536);
    private static List<MissionContact> targets = List.of();
    private static ClientLevel world;
    private static long at, plumeUntil;

    private DailyMissionProxy() {}

    public static void receive(MissionContactPacket packet) {
        world = Minecraft.getInstance().level;
        if (world == null) return;
        at = world.getGameTime();
        if (packet.launch()) plumeUntil = at + 22;
        targets = packet.contacts();
    }

    public static List<MissionContact> contacts() {
        return world != null && world == Minecraft.getInstance().level && world.dimension() == net.minecraft.world.level.Level.OVERWORLD && world.getGameTime() - at <= 60 ? targets : List.of();
    }

    @SubscribeEvent
    public static void unload(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() == world) {
            world = null;
            targets = List.of();
            plumeUntil = 0;
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (contacts().isEmpty() || !FarEffectView.weaponStage(event)) return;
        boolean late = event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL;
        if (!MESH.tryEnter()) return;
        if (late && !FarEffectView.beginWeapon(event)) { MESH.exit(); return; }
        try (WorldRenderState ignored = new WorldRenderState(false)) {
            if (late) FarFxDepth.shader(false, 0f);
            else RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            var matrix = late ? IDENTITY : event.getPoseStack().last().pose();
            var camera = event.getCamera();
            var eye = camera.getPosition();
            var left = camera.getLeftVector();
            var out = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            double tick = world.getGameTime() + event.getPartialTick();
            for (var c : targets) {
                double d = eye.distanceToSqr(c.x(), c.y(), c.z());
                if (d < 360*360 || d > 1800*1800) continue;
                float x=(float)(c.x()-eye.x), y=(float)(c.y()-eye.y), z=(float)(c.z()-eye.z);
                float fade=(float)Math.min(1, Math.min((Math.sqrt(d)-360)/110, (1800-Math.sqrt(d))/120));
                double phase = (tick + Math.floorMod(c.id(), 71)) % 60 / 60;
                String role=c.role();
                boolean aircraft=role.startsWith("CAP_") || role.startsWith("INTERCEPT_");
                boolean armor=role.startsWith("HVT_") || role.equals("CAS_TANK");
                boolean plume=world.getGameTime()<plumeUntil && (role.equals("PAC_LAUNCHER") || role.equals("PAC_INTERCEPTOR"));
                boolean trench=role.startsWith("CAS_");
                if (role.equals("CAS_SOLDIER")) continue;
                float height=aircraft ? 1.5f : armor ? 3 : role.endsWith("RADAR") ? 9 : 6;
                float width=aircraft ? 6 : armor ? 3.5f : 5;
                quad(out,matrix,x,y,z,left.x(),left.z(),width,height,0x343b39,170*fade);
                if (aircraft || c.radiating() && phase<.22)
                    quad(out,matrix,x,y+height,z,left.x(),left.z(),.85f,1.5f,0xff8346,215*fade);
                if (plume || armor || trench) {
                    for (int i=0;i<5;i++) {
                        float a=(float)((phase+i*.2)%1);
                        float rise=plume ? (float)(22+tick-plumeUntil)*2*a : (trench ? 26 : 5)*a;
                        quad(out,matrix,x+a*(armor?10:3),y+rise,z,left.x(),left.z(),1+a*4,4+a*3,
                                plume?0xdde0db:armor?0xad9880:0x5a5b5e,110*fade*(1-a));
                    }
                }
            }
            MESH.drawIfBuilding();
        } finally {
            MESH.discardQuiet();
            MESH.exit();
            if (late) FarEffectView.endWeapon();
        }
    }

    private static void quad(VertexConsumer out, Matrix4f m, float x,float y,float z,float lx,float lz,
                             float width,float height,int rgb,float alpha) {
        for (int i=0; i<4; i++) {
            float offset = (i==0 || i==3 ? -width : width) * (i<2 ? 1 : .72f);
            out.vertex(m,x+lx*offset,y+(i<2?0:height),z+lz*offset)
                    .color(rgb>>16,(rgb>>8)&255,rgb&255,(int)(i<2 ? alpha : alpha*.78)).endVertex();
        }
    }
}
