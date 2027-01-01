package com.yourname.radaraddon.eo;

import java.util.UUID;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.eo.net.EoAction;
import com.yourname.radaraddon.eo.net.EoIntentPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** A flight-view command lease on one real pod. The rack remains a non-emitting seeker. */
public final class EoFlightLaserLink {
    private final EoRackDevice rack;
    private boolean enabled;
    private UUID owner,source;
    private LaserTargetingPodBlockEntity designator;

    public EoFlightLaserLink(EoRackDevice rack){this.rack=rack;}

    /** Called only after a new BEGIN nonce is accepted. Duplicate BEGIN cannot change the mode. */
    public void begin(ServerPlayer player,boolean flightView){
        detach(player);enabled=flightView;
        if(!enabled)return;
        // Reopening T/I may observe the same player's still-running point mission without interrupting it.
        LaserTargetingPodBlockEntity held=EoStations.flightDesignator(player.serverLevel(),player,rack,true);
        if(held!=null&&bind(player,held))mirror(player);
    }

    private boolean bind(ServerPlayer player,LaserTargetingPodBlockEntity pod){
        if(!EoStations.flightDesignatorAvailable(player.serverLevel(),player,rack,pod)||!pod.setUser(player.getUUID()))return false;
        designator=pod;owner=player.getUUID();source=pod.eo().sourceId();
        selectSource();return true;
    }

    private void selectSource(){
        if(designator!=null)rack.eo().setSelectedLaserSource(source,designator.eo().laserCode(),designator.eo().laserGroup());
    }

    private ServerPlayer actor(){
        if(owner==null||!(rack.getLevel() instanceof ServerLevel level))return null;
        return level.getServer().getPlayerList().getPlayer(owner);
    }

    private boolean valid(ServerPlayer player){
        return enabled&&designator!=null&&player!=null&&player.getUUID().equals(owner)&&owner.equals(rack.getUser())
                &&source.equals(designator.eo().sourceId())
                &&EoStations.flightDesignatorAvailable(player.serverLevel(),player,rack,designator);
    }

    /** A loss never silently binds another same-code pod, and cannot shut down a later native pod operator. */
    public EoStationRuntime delegate(){
        if(designator==null)return null;
        ServerPlayer player=actor();
        if(!valid(player)){
            // Sending the post-shot ACK can retire a now empty rack before its EXIT packet.
            // Pin only the original, still loaded physical pod. Never touch a replacement.
            if(player!=null&&!designator.isRemoved()&&designator.getLevel()==player.serverLevel()
                    &&player.serverLevel().hasChunkAt(designator.getBlockPos())
                    &&player.serverLevel().getExistingBlockEntity(designator.getBlockPos())==designator)
                detach(player);
            else{
                designator=null;source=null;owner=null;
                if(player!=null)rack.eo().setLaserEnabled(player,false);
            }
            return null;
        }
        selectSource();return designator.eo();
    }

    private void mirror(ServerPlayer player){
        if(designator==null)return;
        EoStationRuntime actual=designator.eo();selectSource();
        rack.eo().setLaserEnabled(player,actual.laserEnabled());
        Vec3 point=actual.laserHoldPoint();
        if(actual.laserEnabled()&&point!=null)rack.eo().holdLaserPoint(player,point);
    }

    private static void message(ServerPlayer player,String text){player.displayClientMessage(Component.literal(text),true);}

    private void unavailable(ServerPlayer player,String reason){
        LaserLockLedger.status(player.serverLevel(),player.getUUID(),null,rack.eo().laserCode(),
                rack.eo().laserGroup(),false,null,reason);
    }

    /** Invoked by EoStationRuntime only after session identity and sequence acceptance. */
    public boolean handle(ServerPlayer player,EoIntentPacket packet){
        if(!enabled)return false;
        EoAction action=packet.action();
        if(action==EoAction.LASER){
            EoStationRuntime actual=delegate();
            if(actual==null){
                LaserTargetingPodBlockEntity found=EoStations.flightDesignator(player.serverLevel(),player,rack,false);
                if(found==null||!bind(player,found)){
                    rack.eo().setLaserEnabled(player,false);
                    String status=EoStations.unavailable(player.serverLevel(),player,rack);
                    unavailable(player,status);
                    message(player,"BUSY".equals(status)?"本机激光吊舱正忙":"本机未找到已加载的激光吊舱");return true;
                }
                actual=designator.eo();
            }
            boolean next=!actual.laserEnabled();
            if(next&&!designator.setUser(player.getUUID())){
                unavailable(player,"BUSY");message(player,"激光吊舱已被占用");return true;
            }
            if(!actual.setLaserEnabled(player,next)){
                unavailable(player,"NO POD");message(player,"激光吊舱已不可用");return true;
            }
            rack.eo().setLaserEnabled(player,next);selectSource();
            if(next)actual.followLaserDirection(player,rack.computeLookDir(rack.getBlockState()));
            message(player,next?"吊舱激光已开启：F 固定当前照射点":"吊舱激光已关闭");return true;
        }
        EoStationRuntime actual=delegate();
        if(actual==null||!actual.laserEnabled())return false;
        if(action==EoAction.TRACK){
            // Measure the visible rack's current optical axis now. packet.point is never a designation.
            Vec3 point=rack.eo().captureLaserPoint(player.serverLevel());
            if(point==null){message(player,"准星当前无有效激光定点");return true;}
            if(!actual.holdLaserPoint(player,point)){
                rack.eo().setLaserEnabled(player,actual.laserEnabled());message(player,actual.reason());return true;
            }
            if(!rack.eo().holdLaserPoint(player,point)){
                actual.clearLaserPoint(player);message(player,"激光定点未建立");return true;
            }
            selectSource();message(player,"激光已固定：G 解除，L 关闭");return true;
        }
        if(action==EoAction.UNTRACK||action==EoAction.RECENTER){
            actual.clearLaserPoint(player);rack.eo().clearLaserPoint(player);
            if(action==EoAction.RECENTER)return false;
            message(player,"激光定点已解除");return true;
        }
        if(action==EoAction.AIM_WORLD){
            // A client sight hint is only a direction; all point/visibility tests still run on the server.
            Vec3 direction=null;
            if(OpticalTargetRef.finite(packet.point())){
                Vec3 d=packet.point().subtract(rack.eoOrigin());double length=d.length();
                if(length>2&&length<OpticalTuning.AIM_POINT_RANGE)direction=d.scale(1/length);
            }
            if(direction==null){
                double yaw=Math.toRadians(packet.yaw()),pitch=Math.toRadians(packet.pitch());
                direction=new Vec3(-Math.sin(yaw)*Math.cos(pitch),-Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch));
            }
            actual.followLaserDirection(player,direction);
        }else if(action==EoAction.AIM)actual.followLaserDirection(player,rack.eoDirection(packet.yaw(),packet.pitch()));
        return false;
    }

    /** A cached launch is usable only with this exact live physical source and current physical bounds. */
    public boolean canFire(ServerLevel level,WeaponLaunchContext context){
        EoStationRuntime actual=delegate();
        if(actual==null||!actual.laserEnabled()||context==null||context.mode()!=WeaponSeekerMode.LASER
                ||!owner.equals(context.operator())||!source.equals(context.laserSourceId())||context.laserCode()!=actual.laserCode())return false;
        actual.tick(level);
        if(!actual.laserEnabled())return false;
        OpticalLaserSpot spot=OpticalLaserSources.get(level,source,actual.laserCode());
        if(spot==null||spot.group()!=actual.laserGroup()||!owner.equals(spot.operator())||!spot.station()
                ||spot.ownerShip()!=designator.eoOwnShipId()||!OpticalTargetRef.finite(spot.point()))return false;
        double distance=designator.eoOrigin().distanceToSqr(spot.point());
        return Double.isFinite(distance)&&distance>1e-12
                &&distance<=LaserTargetingPodBlockEntity.MAX_LASE_RANGE*LaserTargetingPodBlockEntity.MAX_LASE_RANGE
                &&designator.eoCanAimAt(spot.point());
    }

    /** Keep the last authenticated measurement across a rack switch. Never pin a client cursor or a miss. */
    public void detach(ServerPlayer player){
        if(designator!=null&&player!=null&&owner!=null&&owner.equals(player.getUUID())
                &&owner.equals(designator.getUser())&&!designator.eo().hasSession()
                &&source.equals(designator.eo().sourceId())&&designator.eo().laserHoldPoint()==null){
            EoStationRuntime actual=designator.eo();
            var level=player.serverLevel();
            OpticalLaserSpot last=OpticalLaserSources.get(level,source,actual.laserCode());
            if(last==null)last=OpticalLaserSources.memory(level,source);
            if(last==null||!last.station()||!owner.equals(last.operator())||last.ownerShip()!=designator.eoOwnShipId()
                    ||last.code()!=actual.laserCode()||last.group()!=actual.laserGroup()
                    ||!actual.holdLaserPoint(player,last.point()))actual.setLaserEnabled(player,false);
        }
        designator=null;source=null;owner=null;enabled=false;
        // The closed rack view must not retain a fake mirror task; only the physical pod retains its point.
        if(player!=null&&rack.eo().hasSession())rack.eo().setLaserEnabled(player,false);
    }

    void syncRacks(ServerPlayer player){
        // After the last shot valid() rejects the empty rack. Only recheck the original pod lease.
        if(designator!=null&&!designator.isRemoved()&&designator.getLevel()==player.serverLevel()
                &&player.getUUID().equals(owner)&&owner.equals(designator.getUser())
                &&source.equals(designator.eo().sourceId())){
            designator.refreshRackCache();
            designator.syncRacksToUser();
        }
    }

    public void detach(){detach(actor());}
}
