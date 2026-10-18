package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import com.yourname.radaraddon.network.NukeSpectaclePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Bounded client-only conventional wavefronts. Never spawns a gameplay entity or loads terrain. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID,value=Dist.CLIENT)
public final class ConventionalShockwave {
    private static final ImmediateMeshGuard MESH=new ImmediateMeshGuard("conventionalShockwave",262144);
    private static final List<ConventionalShockwaveBurst> BURSTS=new ArrayList<>();
    private static final List<ConventionalShockwaveBurst> VISIBLE=new ArrayList<>();
    private static ClientLevel world;
    private static long errorsAt;
    private ConventionalShockwave(){}
    private static boolean world(){
        ClientLevel next=Minecraft.getInstance().level;
        if(next!=world){clear();world=next;}return world!=null;
    }
    public static void clear(){
        BURSTS.clear();VISIBLE.clear();ConventionalDebris.clear();world=null;
        if(RenderSystem.isOnRenderThread())ConventionalShockwaveScene.release();
        else RenderSystem.recordRenderCall(ConventionalShockwaveScene::release);
    }
    public static void small(NukeSpectaclePacket msg){
        // Large/medium events carry their actual power through WariumBlastFxPacket.
        if(msg!=null&&msg.kind==WeaponSpectacle.SMALL)spawn(msg.x,msg.y,msg.z,4);
    }
    public static void spawn(double x,double y,double z,double power){
        if(!world()||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Double.isFinite(power)||power<=0)return;
        Vec3 at=new Vec3(x,y,z),camera=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if(at.distanceToSqr(camera)>1200*1200||BURSTS.size()>=48)return;
        long now=world.getGameTime();
        for(var b:BURSTS)if(now-b.born()<=2&&at.distanceToSqr(b.origin())<.25)return;
        int medium=ConventionalShockwaveBurst.AIR;double surface=Double.NaN;
        BlockPos pos=BlockPos.containing(at);
        if(world.hasChunkAt(pos)){
            if(world.getFluidState(pos).is(FluidTags.WATER)){
                medium=ConventionalShockwaveBurst.WATER;
            }else{
                for(int i=0;i<=4;i++){
                    BlockPos p=pos.below(i);if(!world.hasChunkAt(p))break;
                    if(world.getFluidState(p).is(FluidTags.WATER)){
                        medium=ConventionalShockwaveBurst.WATER;surface=p.getY()+world.getFluidState(p).getHeight(world,p)+.04;break;
                    }
                    var shape=world.getBlockState(p).getCollisionShape(world,p);
                    if(!shape.isEmpty()){
                        double top=p.getY()+shape.max(net.minecraft.core.Direction.Axis.Y);
                        if(top<=y+.6){medium=ConventionalShockwaveBurst.GROUND;surface=top+.06;break;}
                    }
                }
            }
        }
        var burst=new ConventionalShockwaveBurst(at,now,Math.max(1,Math.min(36,power)),medium,surface,
                Double.doubleToLongBits(x)^Long.rotateLeft(Double.doubleToLongBits(z),23)^now);
        BURSTS.add(burst);
        if(at.distanceToSqr(camera)<360*360){
            ConventionalDebris.spawn(burst,Minecraft.getInstance().options.particles().get()==ParticleStatus.MINIMAL);
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!world()||Minecraft.getInstance().isPaused())return;
        BURSTS.removeIf(b->world.getGameTime()-b.born()>b.frontLife());
        ConventionalDebris.tick(world);
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){clear();}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel()==world)clear();}
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES||!world()||(BURSTS.isEmpty()&&ConventionalDebris.isEmpty())||!MESH.tryEnter())return;
        var pose=e.getPoseStack();pose.pushPose();
        try{
            var mc=Minecraft.getInstance();Vec3 camera=e.getCamera().getPosition();
            double now=world.getGameTime()+e.getPartialTick();
            boolean minimal=mc.options.particles().get()==ParticleStatus.MINIMAL;
            Vector3f r=new Vector3f(1,0,0).rotate(e.getCamera().rotation()),u=new Vector3f(0,1,0).rotate(e.getCamera().rotation());
            Vec3 right=new Vec3(r.x,r.y,r.z),up=new Vec3(u.x,u.y,u.z);
            VISIBLE.clear();
            for(var b:BURSTS)if(b.origin().distanceToSqr(camera)<1200*1200)VISIBLE.add(b);
            VISIBLE.sort(Comparator.comparingDouble(b->b.origin().distanceToSqr(camera)));
            if(VISIBLE.size()>16)VISIBLE.subList(16,VISIBLE.size()).clear();
            VISIBLE.sort(Comparator.comparingDouble((ConventionalShockwaveBurst b)->b.origin().distanceToSqr(camera)).reversed());
            boolean refract=ConventionalShockwaveShaders.refraction()!=null
                    &&VISIBLE.stream().anyMatch(b->now-b.born()<b.frontLife())&&ConventionalShockwaveScene.capture();
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.setShaderColor(1,1,1,1);
            if(refract){
                ConventionalShockwaveScene.bind();
                var refraction=MESH.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_TEX_COLOR);
                // The nearest eight fronts get scene refraction; orange fragments have their own lifetime.
                for(int i=Math.max(0,VISIBLE.size()-8);i<VISIBLE.size();i++){
                    var b=VISIBLE.get(i);double distance=b.origin().distanceTo(camera);
                    ConventionalShockwaveMesh.refract(refraction,pose.last().pose(),b,camera,right,up,now-b.born(),
                            minimal||distance>180?24:48,(float)ConventionalShockwaveBurst.clamp((1200-distance)/180));
                }
                MESH.drawIfBuilding();
            }
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var out=MESH.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
            ConventionalDebris.render(out,pose.last().pose(),camera,right,up,e.getPartialTick());
            MESH.drawIfBuilding();
        }catch(RuntimeException ex){
            MESH.discardQuiet();long now=System.currentTimeMillis();
            if(now-errorsAt>10000){errorsAt=now;RadarAddonMod.LOGGER.error("Conventional shockwave render failed",ex);}
        }finally{
            RenderSystem.depthMask(true);RenderSystem.enableCull();RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();RenderSystem.setShaderColor(1,1,1,1);pose.popPose();MESH.exit();
        }
    }
}
