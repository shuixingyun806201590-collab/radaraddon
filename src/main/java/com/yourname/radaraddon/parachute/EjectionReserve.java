package com.yourname.radaraddon.parachute;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Server thread only. One entry per separated pilot, never saved or transferred to a respawn. */
public final class EjectionReserve {
    private static final Map<ServerPlayer,EjectionReserve> READY=new IdentityHashMap<>();
    private final ServerLevel level;
    private final int seatId;

    private EjectionReserve(ServerPlayer pilot,int seatId){
        level=pilot.serverLevel();
        this.seatId=seatId;
    }

    public static void arm(ServerPlayer pilot,int seatId){
        StaticLineHooks.unhook(pilot,null);
        StaticLineHooks.disarm(pilot);
        if(seatId==0 || !eligible(pilot))return;
        READY.put(pilot,new EjectionReserve(pilot,seatId));
        EjectionReservePacket.send(pilot,seatId);
    }

    private static boolean eligible(ServerPlayer pilot){
        return pilot.isAlive() && !pilot.isRemoved() && ParachuteItem.canDeploy(pilot);
    }

    static boolean ready(ServerPlayer pilot){
        var reserve=READY.get(pilot);
        if(reserve==null)return false;
        if(reserve.level==pilot.serverLevel() && eligible(pilot))return true;
        clear(pilot);
        return false;
    }

    static void clear(ServerPlayer pilot){
        if(READY.remove(pilot)!=null)EjectionReservePacket.send(pilot,0);
    }

    static void logout(ServerPlayer pilot){READY.remove(pilot);}
    static void shutdown(){READY.clear();}

    static void pull(ServerPlayer pilot,int seatId){
        if(!ready(pilot))return;
        var reserve=READY.get(pilot);
        if(reserve.seatId!=seatId)return;
        // Mount events run inside deploy. Claim first so a repeat cannot start a second canopy.
        READY.remove(pilot);
        var canopy=ParachuteEntity.deploy(reserve.level,pilot,ParachuteEntity.DEFAULT_COLOR,ParachuteEntity.ROUND);
        if(!canopy.isAddedToWorld() || pilot.getVehicle()!=canopy){
            canopy.discard();
            if(reserve.level==pilot.serverLevel() && eligible(pilot)){
                READY.put(pilot,reserve);
                return;
            }
        }else{
            canopy.holdCutUntilReleased();
            canopy.markEjection(pilot);
            pilot.resetFallDistance();
        }
        EjectionReservePacket.send(pilot,0);
    }
}
