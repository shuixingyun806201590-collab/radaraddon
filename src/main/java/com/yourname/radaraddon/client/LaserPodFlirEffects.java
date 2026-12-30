package com.yourname.radaraddon.client;

import java.util.HashSet;
import java.util.Set;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.yourname.radaraddon.client.eo.RackSeekerTile;
import com.yourname.radaraddon.client.eo.RackSightClip;
import com.yourname.radaraddon.client.eo.FlightPhotoFrame;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.thermal.*;
import com.yourname.radaraddon.client.display.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;

/** White-hot thermal surface pass. The main world renderer (including Oculus) finishes normally. */
@OnlyIn(Dist.CLIENT)
public final class LaserPodFlirEffects {
    private static final Minecraft MC=Minecraft.getInstance();
    private static final ResourceLocation POST=new ResourceLocation("radaraddon","shaders/post/flir.json");
    private static final ResourceLocation POST_BHOT=new ResourceLocation("radaraddon","shaders/post/flir_bhot.json");
    /** SCOPE-M1 (card 3.6): the M1 sight's green, scan-lined, coarse look (same program, other uniform values). */
    private static final ResourceLocation POST_M1=new ResourceLocation("radaraddon","shaders/post/flir_m1.json");
    private static final ResourceLocation POST_M1_BHOT=new ResourceLocation("radaraddon","shaders/post/flir_m1_bhot.json");
    /** The tank shares neutral white-hot. Its lower black-hot gain must not affect the pod or M1. */
    private static final int TANK_BHOT=4;
    private static final ResourceLocation[] LOOKS={POST,POST_BHOT,POST_M1,POST_M1_BHOT,
            new ResourceLocation("radaraddon","shaders/post/flir_tank_bhot.json")};
    private static final PostChain[] CHAINS=new PostChain[LOOKS.length];
    private static int chainKey=-1;
    /** Display polarity only (white-hot / black-hot); the server's IR channel is unchanged. */
    private static boolean blackHot;
    private static final ThermalSurfaceCache SURFACES=new ThermalSurfaceCache();
    private static final Set<String> FAILED_RENDERERS=new HashSet<>();
    private static final MultiBufferSource.BufferSource BUFFERS=MultiBufferSource.immediate(new BufferBuilder(262144));
    private static PostChain chain;
    private static RenderTarget owner;
    private static Object resources,world;
    private static boolean failed,maskReady,drawing;
    private static int width,height;
    private static final Matrix4f VIEW=new Matrix4f(),PROJECTION=new Matrix4f();
    private static Vec3 camera=Vec3.ZERO;
    private static long maskNanos;
    private LaserPodFlirEffects(){}

    private static boolean localPass(){
        if (MissileChaseFeedCapture.capturingThermalPose()) return true;
        return FlightPhotoView.cinematic() && RackSeekerTile.localThermal() && !CameraOwnership.feedCapturing()
                && !isFlirActive() && !MC.options.hideGui && MC.screen == null && FlightPhotoView.blend() > .2;
    }

    public static boolean isFlirActive(){
        if(MissileChaseFeedCapture.isCapturing())return false;
        if(MissileChaseCamController.isActive())return MissileChaseCamController.isThermalSeeker();
        return LaserPodClientController.isActive()&&LaserPodClientController.isFlirMode()
                ||m1Active()||RcwsFeedCapture.thermalActive()
                ||WingmanEoFeedCapture.isCapturing()&&DroneStationTgpKeys.flirWanted();
    }
    /**
     * SCOPE-M1 (card 3.6, 7 Q7): an M1 sight shows its thermal channel - the crew's (after its cooling) or a lone modern scope's.
     */
    public static boolean m1Active(){
        return com.yourname.radaraddon.crew.client.CrewGunView.m1Thermal()&&com.yourname.radaraddon.crew.client.CrewGunView.m1ThermalAge()>=com.yourname.radaraddon.crew.client.CrewM1Hud.COOL_TICKS
                ||CannonScopeClientController.isModernThermal() || ModernCannonScopeNvEffects.tankThermalChannel()!=0;
    }
    /** SCOPE-M1: black hot for the M1 look comes from the sight itself; the pod's own choice stays its own. */
    private static int wantKey(){
        int tank = ModernCannonScopeNvEffects.tankThermalChannel();
        if(tank != 0) return tank == com.yourname.radaraddon.tank.client.TankAim.BHOT ? TANK_BHOT : 0;
        if(m1Active()){
            boolean bh=com.yourname.radaraddon.crew.client.CrewGunView.m1Thermal()?com.yourname.radaraddon.crew.client.CrewGunView.m1BlackHot():CannonScopeClientController.loneBlackHot();
            return bh?3:2;
        }
        return blackHot?1:0;
    }
    public static boolean drawingMask(){return drawing;}
    public static boolean isBlackHot(){return blackHot;}
    public static void setBlackHot(boolean value){
        // Rebuild only the post chain; the surface heat cache is built over many frames and stays valid.
        if(blackHot!=value){blackHot=value;maskReady=false;}   // SCOPE-M1 L4: the other chain is picked (kept), not rebuilt
    }
    public static void onFlirChanged(boolean enabled){if(!enabled)destroy();}
    public static void resetChainFailure(){failed=false;FAILED_RENDERERS.clear();ThermalRenderTypes.reset();destroy();}
    private static void destroy(){for(int i=0;i<CHAINS.length;i++){if(CHAINS[i]!=null)CHAINS[i].close();CHAINS[i]=null;}chain=null;chainKey=-1;owner=null;maskReady=false;SURFACES.reset();}
    private static boolean ensure(){
        if(resources!=MC.getResourceManager()||world!=MC.level){resources=MC.getResourceManager();world=MC.level;failed=false;destroy();}
        RenderTarget main=MC.getMainRenderTarget();
        if(chain!=null&&owner!=main)destroy();
        if(failed)return false;
        try{
            int key=wantKey();
            if(CHAINS[key]==null){
                ResourceLocation res=LOOKS[key];
                PostChain built=new PostChain(MC.getTextureManager(),MC.getResourceManager(),main,res);
                built.resize(main.width,main.height);
                ThermalDhDepth.attach(built,()->built.getTempTarget("scene").getDepthTextureId(),main.width,main.height);
                CHAINS[key]=built;
            }
            owner=main;
            if(key!=chainKey){chain=CHAINS[key];chainKey=key;maskReady=false;width=main.width;height=main.height;}
            if(width!=main.width||height!=main.height){
                width=main.width;height=main.height;
                for(PostChain c:CHAINS)if(c!=null)c.resize(width,height);
            }
            return true;
        }catch(Exception e){fail("initialize",e);return false;}
    }
    private static void fail(String phase,Exception e){
        RadarAddonMod.LOGGER.warn("[Thermal] {} failed; inspect render compatibility",phase,e);failed=true;destroy();
    }
    @SubscribeEvent public static void hideMaskName(RenderNameTagEvent event){if(drawing)event.setResult(Event.Result.DENY);}
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void onWorldStage(RenderLevelStageEvent event){
        if(ShaderPipelineCompat.shadowPass())return;
        if((!isFlirActive()&&!localPass())||MC.level==null||MC.player==null){maskReady=false;return;}
        if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_ENTITIES){
            VIEW.set(event.getPoseStack().last().pose());PROJECTION.set(event.getProjectionMatrix());camera=event.getCamera().getPosition();
        }
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        maskReady=false;
        try(WorldRenderState state=new WorldRenderState()){
            PoseStack global=RenderSystem.getModelViewStack();
            if(ThermalShaders.surface()==null||!ensure())return;
            RenderTarget mask=chain.getTempTarget("heat"),scene=chain.getTempTarget("scene");
            // Capture world depth before GameRenderer clears it for the hand. No x-ray outline pass.
            scene.copyDepthFrom(MC.getMainRenderTarget());
            // Heat keeps its own cleared depth: front-most hot surface per pixel, compared with the scene in flir.fsh.
            // Copying scene depth needed a polygon offset to pass LEQUAL, and that fixed offset outgrew the
            // distance-relative tolerance past a few hundred blocks: far ships lost all heat.
            mask.setClearColor(0,0,0,0);mask.clear(Minecraft.ON_OSX);mask.bindWrite(true);
            global.setIdentity();RenderSystem.applyModelViewMatrix();RenderSystem.setProjectionMatrix(PROJECTION,RenderSystem.getVertexSorting());
            PoseStack pose=new PoseStack();pose.mulPoseMatrix(VIEW);
            drawing=true;
            SURFACES.prepare(MC,camera);SURFACES.advance(MC);
            SURFACES.draw(MC,VIEW,PROJECTION,camera,ThermalRenderTypes.mask(TextureAtlas.LOCATION_BLOCKS),ThermalShaders.surface());
            for(Entity entity:MC.level.entitiesForRendering()){
                if(entity==MC.getCameraEntity()||entity==MC.player||entity.isRemoved())continue;
                int heat=ThermalMaterials.entity(entity);
                if(heat==0||entity.distanceToSqr(camera)>5000.0*5000.0||!event.getFrustum().isVisible(entity.getBoundingBox()))continue;
                var renderer=MC.getEntityRenderDispatcher().getRenderer(entity);
                String key=renderer.getClass().getName();if(FAILED_RENDERERS.contains(key))continue;
                Vec3 p=entity.getPosition(event.getPartialTick()).add(renderer.getRenderOffset(entity,event.getPartialTick()));
                pose.pushPose();pose.translate(p.x-camera.x,p.y-camera.y,p.z-camera.z);
                // Normal renderer + normal UV/cutout + custom temperatures. Includes GeckoLib/vehicle meshes.
                MultiBufferSource thermal=type->{
                    var tex=ThermalRenderTypes.texture(type);
                    return new ThermalVertexConsumer(tex==null||type.mode()!=com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS?null:BUFFERS.getBuffer(ThermalRenderTypes.mask(tex)),heat);
                };
                try{renderer.render(entity,Mth.rotLerp(event.getPartialTick(),entity.yRotO,entity.getYRot()),event.getPartialTick(),pose,thermal,0xF000F0);}
                catch(Exception e){FAILED_RENDERERS.add(key);RadarAddonMod.LOGGER.warn("[Thermal] unsupported entity renderer {}",key,e);}
                finally{pose.popPose();BUFFERS.endBatch();}
            }
            drawEmitters(event,pose);
            com.yourname.radaraddon.dhground.client.SoldierProxyRenderer.draw(VIEW,PROJECTION,camera,event.getPartialTick(),true);
            maskReady=true;maskNanos=System.nanoTime();
        }catch(Exception e){fail("surface pass",e);}
        finally{
            drawing=false;
        }
    }
    /**
     * Block entities drawn only by their renderer (campaign vehicles, fleet/PAC launchers; ThermalEmitters): the surface
     * pass sees baked block models only, so they were cold. Re-draw their renderer into the heat mask (10-21).
     */
    @SuppressWarnings({"unchecked","rawtypes"})
    private static void drawEmitters(RenderLevelStageEvent event,PoseStack pose){
        for(net.minecraft.world.level.block.entity.BlockEntity be:com.yourname.radaraddon.thermal.ThermalEmitters.snapshot()){
            if(be.getLevel()!=MC.level||!(be instanceof com.yourname.radaraddon.thermal.ThermalEmitter emitter))continue;
            int heat=emitter.thermalHeat();if(heat<=0)continue;
            net.minecraft.core.BlockPos bp=be.getBlockPos();
            if(bp.distToCenterSqr(camera.x,camera.y,camera.z)>1024.0*1024.0||!event.getFrustum().isVisible(be.getRenderBoundingBox()))continue;
            net.minecraft.client.renderer.blockentity.BlockEntityRenderer renderer=MC.getBlockEntityRenderDispatcher().getRenderer(be);
            if(renderer==null)continue;String key=renderer.getClass().getName();if(FAILED_RENDERERS.contains(key))continue;
            pose.pushPose();pose.translate(bp.getX()-camera.x,bp.getY()-camera.y,bp.getZ()-camera.z);
            MultiBufferSource thermal=type->{
                var tex=ThermalRenderTypes.texture(type);
                return new ThermalVertexConsumer(tex==null||type.mode()!=com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS?null:BUFFERS.getBuffer(ThermalRenderTypes.mask(tex)),heat);
            };
            try{renderer.render(be,event.getPartialTick(),pose,thermal,0xF000F0,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);}
            catch(Exception e){FAILED_RENDERERS.add(key);RadarAddonMod.LOGGER.warn("[Thermal] unsupported block entity renderer {}",key,e);}
            finally{pose.popPose();BUFFERS.endBatch();}
        }
    }
    /** Called after shader-pack composition and before HUD. Never grayscale the HUD or UI itself. */
    public static void composite(float partial){
        if(chain==null||!maskReady||System.nanoTime()-maskNanos>500_000_000L)return;
        boolean local=localPass();
        if(!local&&!isFlirActive())return;
        maskReady=false;
        try(WorldRenderState state=new WorldRenderState()){
            RenderTarget main=MC.getMainRenderTarget();
            RackSightClip clip=null;
            if (MissileChaseFeedCapture.capturingThermalPose()) {
                clip=RackSightClip.feed(main.viewWidth,main.viewHeight);
            } else if(local){
                var window=MC.getWindow();
                int w=window.getGuiScaledWidth(), h=window.getGuiScaledHeight();
                if(w<216||h<184||window.getWidth()<1||window.getHeight()<1)return;
                double scale=window.getGuiScale();
                clip=RackSightClip.interior(w,h,
                        FlightPhotoFrame.sightHalf(w,h,FlightPhotoView.zoom()),
                        scale*main.viewWidth/window.getWidth(),scale*main.viewHeight/window.getHeight(),
                        main.viewWidth,main.viewHeight);
            }
            WorldOpticPass.processColor(chain,main,partial,clip);
        }
        catch(Exception e){fail("composite",e);}
    }
}
