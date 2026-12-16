package com.yourname.radaraddon.client;

import com.yourname.radaraddon.limb.*;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Configurable key opens the seated controller. A selected leg uses R instead of mouse combat/hand bindings. */
final class LimbFootInput {
    static final net.minecraft.client.KeyMapping STUDIO = new net.minecraft.client.KeyMapping(
        "key.radaraddon.limb_studio",net.minecraftforge.client.settings.KeyConflictContext.IN_GAME,
        com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_F9,"key.categories.radaraddon");
    static String shortcut(){return "["+STUDIO.getTranslatedKeyMessage().getString()+"]";}
    private static Object world,vehicle;
    private static long base,ship;
    private static boolean selected,down,holding;
    private static int ticks;
    private static double depth=5;
    static boolean scroll(double amount){
        if(!selected || !down)return false;
        depth=Math.max(1,Math.min(64,depth+amount*.5));return true;
    }
    static boolean enabled(){return selected;}
    static void select(long id,long key){
        Minecraft mc=Minecraft.getInstance();
        world=mc.level;vehicle=mc.player.getVehicle();
        ship=id;base=key;selected=true;down=holding=false;
    }
    static void tick(Minecraft mc){
        boolean valid=mc.player!=null && mc.level!=null && mc.screen==null && mc.isWindowActive()
            && mc.player.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity
            && LimbSeat.cell(mc.player)!=null;
        if(selected && (!valid || world!=mc.level || vehicle!=mc.player.getVehicle())){
            if(holding && world==mc.level && mc.player!=null) send(LimbStudioPacket.CANCEL,Vec3.ZERO);
            selected=down=holding=false; world=vehicle=null;
        }
        boolean clicked=false;
        while(STUDIO.consumeClick())clicked=true;
        if(!valid)return;
        long window=mc.getWindow().getWindow();
        if(clicked && LimbStationClient.state()!=null) LimbStudioPacket.send(LimbStudioPacket.OPEN,new CompoundTag());
        if(!selected)return;
        boolean press=GLFW.glfwGetKey(window,GLFW.GLFW_KEY_R)==GLFW.GLFW_PRESS;
        if(press && !down)ticks=0;
        if(press || down){
            var camera=mc.gameRenderer.getMainCamera();
            Vec3 dir=Vec3.directionFromRotation(camera.getXRot(),camera.getYRot());
            Vec3 eye=camera.getPosition();
            var hit=mc.level.clip(new net.minecraft.world.level.ClipContext(eye,eye.add(dir.scale(64)),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player));
            if(press && ++ticks>=4 && ticks%2==0){
                holding=true;
                double range=Math.max(2,Math.min(hit.getLocation().distanceTo(eye),mc.player.getEyePosition().distanceTo(eye)+depth));
                send(LimbStudioPacket.DRAG,eye.add(dir.scale(range)).add(0,.45,0));
            }else if(!press){
                if(holding)send(LimbStudioPacket.CANCEL,Vec3.ZERO);
                else if(hit.getType()!=net.minecraft.world.phys.HitResult.Type.MISS)send(LimbStudioPacket.STEP,hit.getLocation());
                holding=false;
            }
        }
        down=press;
    }
    private static void send(int op,Vec3 v){
        CompoundTag t=new CompoundTag();
        t.putLong("ship",ship);t.putLong("base",base);
        t.putDouble("x",v.x);t.putDouble("y",v.y);t.putDouble("z",v.z);
        LimbStudioPacket.send(op,t);
    }
}
