package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.crew.CrewVehicleData;
import com.yourname.radaraddon.crew.backend.CrewCampaignUnits;
import com.yourname.radaraddon.turret.TurretLease;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static com.yourname.radaraddon.tank.TankInputPacket.*;

/** One authenticated player per hull. External ticking also covers shipyard chunks that stop ticking entities. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class TankSeatSessions {
    private static final Map<UUID,TankSeatSession> USERS=new HashMap<>();
    private static final Map<Long,TankSeatSession> HULLS=new HashMap<>();
    private TankSeatSessions() {}

    public static boolean driving(long ship) { return ship>0 && HULLS.containsKey(ship); }
    public static boolean controls(ServerLevel level,BlockPos gun) {
        for(var s:USERS.values()) if(s.level==level && s.controls(gun)) return true;
        return false;
    }
    public static int token(ServerPlayer player) {
        var s=USERS.get(player.getUUID());
        return s!=null && s.rider==player && (s.entity==null || player.getVehicle()==s.entity)?s.token:0;
    }
    public static boolean playerOccupied(ServerLevel level,BlockPos pos) {
        for(var s:USERS.values()) if(s.level==level && s.pos.equals(pos)) return true;
        return false;
    }
    public static boolean occupied(ServerLevel level,BlockPos pos) {
        if (playerOccupied(level, pos)) return true;
        var ce = CrewSeats.seatEntityAt(level, pos);
        return ce != null && !ce.getPassengers().isEmpty();
    }
    static boolean allowed(ServerPlayer player,long ship) {
        return ship==0 || (CrewVehicleData.permitsDrive(player.serverLevel().getServer(),ship,player.getUUID())
                && !CrewCampaignUnits.campaignUnit(player.serverLevel(),ship));
    }
    public static boolean sit(ServerLevel level,BlockPos pos,ServerPlayer player) {
        if(!VsPhysics.isLiveLevel(level) || player.serverLevel()!=level || !player.isAlive() || player.isSpectator()
                || player.isPassenger() || USERS.containsKey(player.getUUID())
                || !(ExistingBlockEntities.get(level,pos) instanceof TankSeatBlockEntity seat)) return false;
        Object ship=TankFeed.carrier(level,pos);
        long id=VsPhysics.shipId(ship);
        Vec3 at=TankTopology.center(level,pos,ship), eye=CrewSeats.worldPos(player);
        if(at==null || eye==null || at.distanceToSqr(eye)>64 || id<0 || (ship==null && VsPhysics.isShipyardBlock(level,pos))) return false;
        if(id==0) {
            var ring=com.yourname.radaraddon.turret.TurretFrames.ringAt(level,pos);
            for(var s:USERS.values()) if(ring!=null && s.level==level && ring.isLive(s.pos)) return false;
        }
        if(occupied(level,pos) || !allowed(player,id)) {
            player.displayClientMessage(Component.literal("指挥席已占用或无权操作本车"),true);
            return false;
        }
        var entity=new TankSeatEntity(TankContent.SEAT_ENTITY.get(),level);
        entity.bind(pos,at);
        if(!level.addFreshEntity(entity)) return false;
        if(!player.startRiding(entity,true) || player.getVehicle()!=entity) {
            entity.discard();
            return false;
        }
        var session=new TankSeatSession(player,entity,seat,ship);
        if(session.blocked()){
            player.stopRiding();
            entity.discard();
            return false;
        }
        USERS.put(player.getUUID(),session);
        if(id>0) {
            HULLS.putIfAbsent(id,session);
            TankCrewAi.playerTookOver(id);
        }
        seat.powered(true);
        session.tick();
        return USERS.get(player.getUUID())==session;
    }
    public static void input(ServerPlayer player,TankInputPacket packet) {
        if(!packet.valid() || token(player)!=packet.token()) return;
        var s=USERS.get(player.getUUID());
        if(s==null || player.serverLevel()!=s.level || !player.isAlive() || player.isSpectator()) return;
        if((packet.keys()&EXIT)!=0) {
            close(s);
            return;
        }
        s.accept(packet);
    }
    static boolean driver(TankSeatSession s){
        return s.entity!=null && (s.id<=0 || HULLS.get(s.id)==s);
    }
    public static boolean openOptic(ServerPlayer p,net.minecraft.world.level.block.entity.BlockEntity target){
        var l=p.serverLevel();
        if(USERS.containsKey(p.getUUID()) || p.isSpectator() || !p.isAlive() || p.isPassenger())return false;
        var session=new TankSeatSession(p,target);
        if(!session.ownsStation())return false;
        USERS.put(p.getUUID(),session);
        session.tick();
        return true;
    }
    static void left(ServerPlayer rider,TankSeatEntity entity) {
        var s=USERS.get(rider.getUUID());
        if(s!=null && s.entity==entity) close(s);
    }
    static void close(TankSeatSession s) {
        if(!USERS.remove(s.rider.getUUID(),s)) return;
        HULLS.remove(s.id,s);
        s.release();
        if(s.entity!=null){
            if(s.rider.getVehicle()==s.entity)s.rider.stopRiding();
            if(!s.entity.isRemoved())s.entity.discard();
            for(var other:USERS.values())if(s.id>0 && other.id==s.id && other.entity!=null)HULLS.putIfAbsent(s.id,other);
        }
        if(s.rider.connection!=null && !s.rider.hasDisconnected())
            TankNetwork.send(s.rider,TankStatePacket.closed(s.entity==null?-1:s.entity.getId()));
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if(event.phase!=TickEvent.Phase.END || USERS.isEmpty()) return;
        for(var s:List.copyOf(USERS.values())) s.tick();
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if(event.getEntity() instanceof ServerPlayer sp) {
            var s=USERS.get(sp.getUUID());
            if(s!=null) close(s);
        }
    }
    @SubscribeEvent public static void stopping(ServerStoppingEvent event) {
        for(var s:List.copyOf(USERS.values())) close(s);
    }

    /** The ring applies a rotation through minus its yaw about +Y. MC yaw is atan2(-x,z). */
    static float bearing(Vec3 vector) { return (float)Math.toDegrees(Math.atan2(-vector.x,vector.z)); }
    static float ringCommand(Quaterniondc rotation,Vec3 world,float facing) {
        Vector3d local=new Quaterniond(rotation).invert().transform(new Vector3d(world.x,world.y,world.z));
        return Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-local.x,local.z))-facing);
    }
    /** On a rolled hull the gravity correction has a local azimuth component as well as elevation. */
    static Vec3 compensatedBearing(Vec3 aim,TankAmmoKind kind,int caliber,double range) {
        if(range<=0 || kind==null) return aim;
        return TankFlight.compensate(kind,aim,Math.max(0,range-TankGunSpec.of(caliber).muzzleOffset())).normalize();
    }
    static Vec3 demand(Vec3 previous,TankInputPacket input,boolean panorama) {
        boolean independent=(input.keys()&FREE)!=0 || panorama && (input.keys()&CITV)!=0;
        if(independent) return (input.keys()&SLEW)==0?previous:Vec3.directionFromRotation(input.viewPitch(),input.viewYaw()).normalize();
        return Vec3.directionFromRotation(input.pitch(),input.yaw()).normalize();
    }
    static int ammoSlot(int keys) {
        int bits=(keys&(AMMO1|AMMO2|AMMO3|AMMO4))/AMMO1;
        return Integer.bitCount(bits)==1?Integer.numberOfTrailingZeros(bits)+1:0;
    }
    static boolean select(ITankMainGun gun,int slot,boolean force) {
        if(slot<1 || slot>4) return false;
        TankAmmoKind kind=TankAmmoKind.values()[slot-1];
        if(!kind.allowed(gun.caliber())) return false;
        return force?gun.forceAmmoType(kind):gun.selectAmmoType(kind);
    }
    static void lay(ITankMainGun gun,Vec3 demand,double range) {
        gun.setAimCommand(demand,range>0 && range<=TankLaser.LIMIT?range:0,true);
    }
    static void letGo(TurretRingBlockEntity ring) {
        if(ring!=null && !ring.isRemoved()) ring.halt(TurretLease.HAND);
    }
}
