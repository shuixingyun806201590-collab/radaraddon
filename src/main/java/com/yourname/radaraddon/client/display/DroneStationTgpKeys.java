package com.yourname.radaraddon.client.display;

import java.util.ArrayDeque;
import java.util.UUID;
import java.util.function.IntConsumer;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.client.EoWeapons;
import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.LaserPodFlirEffects;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.eo.EoClientSession;
import com.yourname.radaraddon.client.eo.EoKeys;
import com.yourname.radaraddon.eo.OpticalChannel;
import com.yourname.radaraddon.eo.net.EoAction;
import com.yourname.radaraddon.network.DroneStationActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.wingman.DroneStationMenu;
import com.yourname.radaraddon.wingman.WingmanPodProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Explicit panel actions share the same nonce/sequence EO control session as the full camera. */
public final class DroneStationTgpKeys {
    private static BlockPos controlledStation;
    private static UUID controlledSession;
    private static int controlledSelection, aimTick, waitingTicks;
    private static boolean flirWanted;
    private static int pendingStore=-1;
    private static final ArrayDeque<EoAction> PENDING=new ArrayDeque<>();
    private DroneStationTgpKeys() {}
    public static boolean lasing(){var state=EoClientSession.state();return controlledStation!=null&&state!=null&&controlledStation.equals(state.pos)&&state.laser;}
    public static boolean flirWanted(){return flirWanted;}
    public static boolean flirShown(){return flirWanted&&!ShaderPipelineCompat.packInUse();}
    public static boolean keyPressed(DroneStationMenu menu,int key,int scan,int pipX,int pipY,int pipW,int pipH,IntConsumer selectStore){
        if(menu==null)return false;
        for(KeyMapping mapping:mappings())if(mapping.matches(key,scan))return mapped(menu,mapping);
        if(key>=GLFW.GLFW_KEY_1&&key<=GLFW.GLFW_KEY_6){
            if(!WingmanPodProfile.byOrdinal(menu.profileOrd).weaponsAllowed()){hint("静默禁武");return true;}
            int slot=key-GLFW.GLFW_KEY_1;if(selectStore!=null)selectStore.accept(slot);
            select(menu,slot);return true;
        }
        return false;
    }
    /** Only used over the EO view, so mouse remaps cannot consume unrelated GUI buttons. */
    public static boolean mousePressed(DroneStationMenu menu,int button){
        if(menu==null)return false;
        for(KeyMapping mapping:mappings())if(mapping.matchesMouse(button))return mapped(menu,mapping);
        return false;
    }
    private static KeyMapping[] mappings(){return new KeyMapping[]{KeyBindings.HUD_EO,EoKeys.TRACK,EoKeys.UNTRACK,EoKeys.LASER,EoKeys.CHANNEL};}
    private static boolean mapped(DroneStationMenu menu,KeyMapping mapping){
        if(mapping==KeyBindings.HUD_EO){
            RadarAddonNetwork.sendToServer(new DroneStationActionPacket(menu.getBlockPos(),DroneStationActionPacket.Action.OPEN_EO));return true;
        }
        if(mapping==EoKeys.TRACK){track(menu);hint("光电捕获请求");return true;}
        if(mapping==EoKeys.UNTRACK){WingmanEoFeedCapture.clearStab();WingmanEoFeedCapture.holdLookAsGimbal();request(menu,EoAction.UNTRACK);return true;}
        request(menu,mapping==EoKeys.LASER?EoAction.LASER:EoAction.CHANNEL);return true;
    }
    /** Only call from an actual operator action, never from passive feed rendering. */
    public static void control(DroneStationMenu menu){
        if(menu==null)return;
        if(controlledStation!=null&&controlledStation.equals(menu.getBlockPos())&&controlledSelection==menu.selected)return;
        if(controlledStation!=null)release();
        controlledStation=menu.getBlockPos().immutable();controlledSelection=menu.selected;
        waitingTicks=0;EoClientSession.begin(controlledStation);controlledSession=EoClientSession.sessionId();
    }
    public static void track(DroneStationMenu menu){request(menu,EoAction.TRACK);WingmanEoFeedCapture.armFollowLock();}
    public static void select(DroneStationMenu menu,int slot){control(menu);pendingStore=slot;flush();hint("挂架 "+(slot+1));}
    public static void fire(DroneStationMenu menu,int slot){control(menu);pendingStore=slot;request(menu,EoAction.FIRE);}
    private static void request(DroneStationMenu menu,EoAction action){
        control(menu);if(PENDING.size()<8)PENDING.addLast(action);flush();
    }
    private static void flush(){
        if(controlledStation==null||!java.util.Objects.equals(controlledSession,EoClientSession.sessionId())||!EoClientSession.ready())return;
        sendAim();
        if(pendingStore>=0){EoWeapons.sendSelect(controlledStation,pendingStore,LaserPodRackScan.FCR_MAX_SLOTS);pendingStore=-1;}
        while(!PENDING.isEmpty()){
            EoAction action=PENDING.removeFirst();EoClientSession.action(action);
            if(action==EoAction.TRACK)WingmanEoFeedCapture.markTrackRequest(EoClientSession.lastSentSequence());
        }
    }
    public static void tickAim(BlockPos station){
        if(controlledStation==null)return; // Viewing the feed alone never takes control or starts queries.
        if(!java.util.Objects.equals(controlledSession,EoClientSession.sessionId())){release();return;}
        Minecraft mc=Minecraft.getInstance();
        if(station==null||!controlledStation.equals(station)||mc.player==null
                ||!(mc.player.containerMenu instanceof DroneStationMenu menu)||menu.selected!=controlledSelection){release();return;}
        if(!EoClientSession.ready()){
            if(++waitingTicks>60){hint("光电设备忙碌或连接未确认");release();}return;
        }
        var state=EoClientSession.state();boolean thermal=state!=null&&state.channel==OpticalChannel.THERMAL.ordinal();
        if(flirWanted!=thermal){flirWanted=thermal;LaserPodFlirEffects.onFlirChanged(thermal);}
        if(++aimTick%2==0)flush();
    }
    public static void onClosed(BlockPos station){
        if(controlledStation!=null&&controlledStation.equals(station))release();
        if(flirWanted){flirWanted=false;LaserPodFlirEffects.onFlirChanged(false);}WingmanEoFeedCapture.clearStab();
    }
    private static void release(){
        if(java.util.Objects.equals(controlledSession,EoClientSession.sessionId()))EoClientSession.end();
        controlledStation=null;controlledSession=null;PENDING.clear();pendingStore=-1;aimTick=0;waitingTicks=0;
    }
    private static void sendAim(){EoClientSession.sendAim(WingmanEoFeedCapture.gimbalYaw(),WingmanEoFeedCapture.gimbalPitch(),WingmanEoFeedCapture.zoomMul());}
    private static void hint(String message){Minecraft mc=Minecraft.getInstance();if(mc.player!=null)mc.player.displayClientMessage(Component.literal("§a"+message),true);}
}
