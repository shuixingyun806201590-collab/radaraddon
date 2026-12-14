package com.yourname.radaraddon.testflight.craft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.client.CameraOwnership;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.testflight.craft.EscapeMotion;
import com.yourname.radaraddon.testflight.craft.EscapeSeat;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.RenderBlockScreenEffectEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** One shared seat-space transform for the block model, the actual rider and the camera eye. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class EscapeSeatRenderer extends EntityRenderer<EscapeSeat> {
    private static final float PIVOT=.525f;
    @SubscribeEvent public static void cabinOverlay(RenderBlockScreenEffectEvent e){
        if(e.getOverlayType()==RenderBlockScreenEffectEvent.OverlayType.BLOCK && e.getPlayer()!=null
                && EscapeSeat.carryingPilot(e.getPlayer()))e.setCanceled(true);
    }
    private static boolean cameraError;
    private static Vec3 entry,entryOffset;
    private static long entryTime;
    private static int lastRideId=-1;
    static void takeView(Minecraft mc){
        entry=mc.options.getCameraType().isFirstPerson()?null:mc.gameRenderer.getMainCamera().getPosition();
        entryOffset=null;
        entryTime=System.nanoTime();
    }
    public EscapeSeatRenderer(EntityRendererProvider.Context context){super(context);}
    private static Quaternionf tilt(EscapeSeat seat,float pt){
        float yaw=(float)Math.toRadians(seat.getYRot());
        return new Quaternionf().rotateY(-yaw).rotateX((float)Math.toRadians(seat.pitch(pt)))
            .rotateZ((float)Math.toRadians(seat.bank(pt))).rotateY(yaw);
    }
    private static void rotate(PoseStack pose,EscapeSeat seat,float pt,float height){
        pose.translate(0,height,0);
        pose.mulPose(tilt(seat,pt));
        pose.translate(0,-height,0);
    }
    @Override public void render(EscapeSeat seat,float yaw,float pt,PoseStack pose,MultiBufferSource buffers,int light){
        // A terrain section can be uncompiled at speed. Draw the occupied local chair in
        // the player's pass so a visible third-person rider cannot lose their cushion.
        var mc=Minecraft.getInstance();
        if(mc.player!=null && mc.player.getVehicle()==seat && !mc.options.getCameraType().isFirstPerson())return;
        draw(seat,pt,pose,buffers,light);
    }
    private static void draw(EscapeSeat seat,float pt,PoseStack pose,MultiBufferSource buffers,int light){
        pose.pushPose();
        try{
            rotate(pose,seat,pt,PIVOT);
            pose.mulPose(Axis.YP.rotationDegrees(180-seat.getYRot()));
            pose.translate(-.5,0,-.5);
            var state=MianbaosModernwarfareModBlocks.SEATBLOCK.get().defaultBlockState();
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state,pose,buffers,light,OverlayTexture.NO_OVERLAY);
        }finally{pose.popPose();}
    }
    @Override public ResourceLocation getTextureLocation(EscapeSeat entity){return InventoryMenu.BLOCK_ATLAS;}

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void before(RenderPlayerEvent.Pre event){
        if(event.getEntity().getVehicle() instanceof EscapeSeat seat){
            event.getPoseStack().pushPose();
            var player=event.getEntity();
            float pt=event.getPartialTick();
            var mc=Minecraft.getInstance();
            if(player==mc.player && !mc.options.getCameraType().isFirstPerson()){
                var pose=event.getPoseStack();
                // Use the same interpolated centre even if a late vanilla position correction
                // updated the player's previous position in the middle of this frame.
                var delta=seat.getPosition(pt).subtract(player.getPosition(pt));
                pose.translate(delta.x,delta.y,delta.z);
                draw(seat,pt,pose,event.getMultiBufferSource(),event.getPackedLight());
                pose.translate(0,seat.getPassengersRidingOffset()+player.getMyRidingOffset(),0);
            }
            rotate(event.getPoseStack(),seat,pt,PIVOT+.025f);
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void after(RenderPlayerEvent.Post event){
        if(event.getEntity().getVehicle() instanceof EscapeSeat)event.getPoseStack().popPose();
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void follow(ViewportEvent.ComputeCameraAngles event){
        var mc=Minecraft.getInstance();
        if(mc.player==null || !(mc.player.getVehicle() instanceof EscapeSeat seat)
                || event.getCamera()!=mc.gameRenderer.getMainCamera() || mc.getCameraEntity()!=mc.player
                || CameraOwnership.detachedWorldCamera() || CameraOwnership.observerBlocked())return;
        if(lastRideId!=seat.getId()){
            lastRideId=seat.getId();
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[EscapeRide] id={} firstCameraTick={} view={}",
                lastRideId,seat.rideTickIndex(),mc.options.getCameraType());
        }
        VsPhysics.clearShipDrag(mc.player);
        float pt=(float)event.getPartialTick();
        double age=seat.age(pt),boost=EscapeMotion.impulse(age);
        boolean first=mc.options.getCameraType().isFirstPerson();
        var centre=seat.getPosition(pt).add(0,PIVOT,0);
        Vector3f eye=tilt(seat,pt).transform(new Vector3f(0,mc.player.getEyeHeight()-.025f-PIVOT,0));
        Vec3 at=centre.add(eye.x,eye.y,eye.z);
        if(!first){
            // A closed canopy collapses the vanilla camera boom onto the pilot. During
            // ignition retain the orbit in either F5 direction, then restore terrain clipping.
            Vec3 boom=event.getCamera().getPosition().subtract(mc.player.getEyePosition(pt));
            if(age<8 && boom.lengthSqr()<16){
                var look=event.getCamera().getLookVector();
                var orbit=new Vec3(-look.x*4,-look.y*4,-look.z*4);
                boom=orbit.lerp(boom,EscapeMotion.cameraClipWeight(age));
            }
            at=at.add(boom);
            if(entry!=null && age<9 && System.nanoTime()-entryTime<1_000_000_000L && entry.distanceToSqr(at)<48*48){
                // Blend the old camera OFFSET, never a fixed world point behind a fast jet.
                if(entryOffset==null)entryOffset=entry.subtract(at);
                double t=age/9;
                at=at.add(entryOffset.scale(1-t*t*(3-2*t)));
            }else entry=null;
        }
        event.setRoll(event.getRoll()+(first?.88f:.28f)*seat.bank(pt)+(float)(Math.sin(age*2.7)*boost*.7));
        event.setPitch(event.getPitch()+(first?.66f:.21f)*seat.pitch(pt)+(float)(Math.cos(age*2.2)*boost*.45));
        try {CameraPositions.set(event.getCamera(),at);}
        catch(ReflectiveOperationException ex){
            if(!cameraError)com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Seat camera uses passenger view",ex);
            cameraError=true;
        }
    }
}
