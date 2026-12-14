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
    private static boolean cameraError;
    private static Vec3 entry;
    private static long entryTime;
    static void takeView(Minecraft mc){
        entry=mc.options.getCameraType().isFirstPerson()?null:mc.gameRenderer.getMainCamera().getPosition();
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
            rotate(event.getPoseStack(),seat,event.getPartialTick(),PIVOT+.025f);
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
        VsPhysics.clearShipDrag(mc.player);
        float pt=(float)event.getPartialTick();
        double age=seat.age(pt),boost=EscapeMotion.impulse(age);
        boolean first=mc.options.getCameraType().isFirstPerson();
        var centre=seat.getPosition(pt).add(0,PIVOT,0);
        Vector3f eye=tilt(seat,pt).transform(new Vector3f(0,mc.player.getEyeHeight()-.025f-PIVOT,0));
        Vec3 at=centre.add(eye.x,eye.y,eye.z);
        if(!first){
            // Preserve vanilla third-person orbit, reversed view and collision-shortened boom.
            at=at.add(event.getCamera().getPosition().subtract(mc.player.getEyePosition(pt)));
            if(entry!=null && age<9 && System.nanoTime()-entryTime<1_000_000_000L && entry.distanceToSqr(at)<128*128){
                double t=age/9;
                at=entry.lerp(at,t*t*(3-2*t));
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
