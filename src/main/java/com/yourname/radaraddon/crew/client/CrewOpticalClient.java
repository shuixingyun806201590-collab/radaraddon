package com.yourname.radaraddon.crew.client;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Crew authority remains live while the existing EO camera and controls own mouse input. */
public final class CrewOpticalClient {
    private static CrewOpticalEnterPacket entry;
    private static net.minecraft.world.level.Level flightWorld;
    private static long flightShip=-1;
    private CrewOpticalClient() {}
    public static void reset() { entry=null;flightWorld=null;flightShip=-1; }
    public static boolean active() { return entry!=null && LaserPodClientController.isActive && entry.position().equals(LaserPodClientController.activePodPos); }
    /** Ordinary crew hotkeys yield to either physical EO or an in-flight/no-signal camera. */
    public static boolean inputOwned() { return LaserPodClientController.isActive || MissileChaseCamController.isActive(); }
    private static long seatedShip() {
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || !mc.player.isAlive() || mc.player.isSpectator()
            || !(mc.player.getVehicle() instanceof CrewSeatEntity seat) || seat.seatCell()==null
            || (seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER && seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER))return -1;
        var ship=VsPhysics.shipAt(mc.level,seat.seatCell());return ship==null?-1:VsPhysics.shipId(ship);
    }
    /** Called before the native chase captures its return camera; never creates a launch or a lock. */
    public static void flightEntered() {
        flightShip=seatedShip();flightWorld=flightShip<0?null:Minecraft.getInstance().level;
        if(flightShip>=0)CrewGunView.beginOptical();
    }
    public static boolean flightTick() {
        if(!MissileChaseCamController.isActive()) { flightWorld=null;flightShip=-1;return false; }
        if(flightShip<0)return false;
        var mc=Minecraft.getInstance();var status=CrewGunView.status();
        if(mc.level!=flightWorld || seatedShip()!=flightShip) {
            MissileChaseCamController.exit();flightWorld=null;flightShip=-1;
        }
        // The missile view does not lay or fire the turret. The other seat can take over normally.
        if(status!=null)CrewGunView.opticalInput(false,0,0,status.weaponEpoch);
        return true;
    }
    public static void enter(CrewOpticalEnterPacket packet) {
        var mc=Minecraft.getInstance();var status=CrewGunView.status();
        if(mc.level==null || mc.player==null || !(mc.player.getVehicle() instanceof CrewSeatEntity)
            || status==null || status.shipId!=packet.ship() || status.weaponEpoch!=packet.epoch())return;
        entry=packet;if(frame(1)==null) { entry=null;mc.player.displayClientMessage(Component.translatable("crew.radaraddon.optical_sync"),true);return; }
        CrewGunView.beginOptical();
        // A dedicated crew packet identifies the exact source; no wingman-station semantics are reused.
        LaserPodClientController.enter(packet.position(),0,-1,.28f,0,0,0,false);
    }
    public static CrewOpticalFrame frame(float partial) {
        var mc=Minecraft.getInstance();if(entry==null || mc.level==null || !mc.level.hasChunkAt(entry.position()))return null;
        var ship=VsPhysics.shipAt(mc.level,entry.position());if(ship==null || VsPhysics.shipId(ship)!=entry.ship())return null;
        AbstractContraptionEntity source=null;var state=mc.level.getBlockState(entry.position());
        if(entry.entity()!=0) {
            if(!(mc.level.getEntity(entry.entity()) instanceof AbstractContraptionEntity ace) || ace.isRemoved() || ace.getContraption()==null)return null;
            if(!ace.getContraption().anchor.offset(entry.local()).equals(entry.position()))return null;
            var info=ace.getContraption().getBlocks().get(entry.local());if(info==null)return null;
            source=ace;state=info.state();
        }
        return CrewOpticalGeometry.frame(mc.level,entry.position(),source,entry.local(),state,partial,true);
    }
    /** Called by CrewGunView before its ordinary sight/trigger processing. */
    public static boolean tick() {
        if(entry==null)return false;
        var mc=Minecraft.getInstance();var status=CrewGunView.status();
        if(!active() || mc.player==null || !(mc.player.getVehicle() instanceof CrewSeatEntity) || frame(1)==null
            || status==null || status.shipId!=entry.ship() || status.weaponEpoch!=entry.epoch()) {
            if(active())LaserPodClientController.exit();entry=null;CrewGunView.opticalInput(false,0,0,0);return true;
        }
        CrewGunView.opticalInput(true,LaserPodClientController.getLookYaw(),LaserPodClientController.getLookPitch(),entry.epoch());return true;
    }
}
