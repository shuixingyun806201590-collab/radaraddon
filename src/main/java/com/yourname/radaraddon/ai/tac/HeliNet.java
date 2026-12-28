package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.logistics.SupplyBaseEndpoint;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.*;
import static com.yourname.radaraddon.ai.tac.HeliRequest.*;
import static com.yourname.radaraddon.ai.tac.HeliPlanner.*;

public final class HeliNet {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon","heli_orders"),()->"1","1"::equals,"1"::equals);
    private static final Map<ServerPlayer,Long> reads=new WeakHashMap<>(), edits=new WeakHashMap<>();
    public static void init(){
        CHANNEL.registerMessage(0,HeliRequest.class,HeliRequest::encode,HeliRequest::decode,HeliRequest::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1,HeliSnapshot.class,HeliSnapshot::encode,HeliSnapshot::decode,HeliSnapshot::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    public static void send(HeliRequest p){CHANNEL.sendToServer(p);}

    static void handle(ServerPlayer player,HeliRequest q){
        ServerLevel l=player.serverLevel();
        if(!player.isAlive() || player.isSpectator() || q.action()>MOVE || l!=l.getServer().overworld())return;
        var limits=q.action()==READ?reads:edits;
        long now=l.getGameTime();
        if(now<limits.getOrDefault(player,-1L))return;
        limits.put(player,now+(q.action()==READ?8:2));
        var result=new CompoundTag();
        var list=new ListTag();
        var contacts=new ListTag();
        var sent=new HashSet<Object>();
        var backend=SupplyBaseEndpoint.current();
        int accepted=0;
        for(var s:AirSupportOps.all()){
            if(!s.gunship() || !s.owner.equals(player.getUUID()) || !s.dim.equals(l.dimension()) ||
                    s.state!=AirSupportSortie.LOITER || list.size()>=32)continue;
            HeliPilot p=HeliDriver.pilot(s.shipId);
            if(p==null || p.body==null || p.dead || p.support==null || p.transport())continue;
            if(backend!=null && !backend.canCommand(l,s.owner,s.shipId))continue;
            boolean selected=false;
            for(long id:q.sorties())if(id==s.id){selected=true;break;}
            if(selected && q.action()!=READ && apply(l,q,s,p,accepted))accepted++;
            var row=new CompoundTag();var m=p.mission;var at=p.location();
            row.putLong("id",s.id);point(row,at);
            row.putBoolean("hold",m.hold);row.putBoolean("ready",p.combat.ready());
            row.putInt("gun",p.stores.gun);row.putInt("ir",p.stores.rounds(KIND_AA));
            row.putInt("laser",p.stores.rounds(KIND_AGM));row.putInt("tv",p.stores.rounds(KIND_TV)+p.stores.rounds(KIND_KH));
            row.putInt("pod",p.stores.rounds(KIND_RK));
            for(var rack:p.stores.racks)row.putBoolean(switch(rack.type){
                case KIND_AGM -> "laserRack"; case KIND_AA -> "irRack"; case KIND_TV, KIND_KH -> "tvRack";case KIND_RK -> "podRack";
                default -> "empty";
            },true);
            row.putInt("state",m.state);
            row.putInt("seconds",HeliRules.remaining(
                    com.yourname.radaraddon.logistics.FastCd.deadline(l,m.finish,HeliMission.DURATION),now));
            if(m.focus!=null && p.target!=null && m.focus.same(p.target) && p.los){
                row.putDouble("tx",p.target.pos.x);row.putDouble("tz",p.target.pos.z);
            }
            list.add(row);
            if(!selected || m.state!=HeliMission.STATION)continue;
            for(var g:p.seen){
                if(contacts.size()>=64)break;
                Object key=g.shipId>0?Long.valueOf(g.shipId):g.player;
                if(key==null || sent.contains(key) || !HeliContacts.clear(l,at,g))continue;
                sent.add(key);
                var t=new CompoundTag();point(t,g.pos);t.putLong("ship",g.shipId);
                if(g.shipId<=0)t.putUUID("mob",g.player);
                contacts.add(t);
            }
        }
        result.put("units",list);result.put("foes",contacts);
        if(q.action()!=READ)result.putString("note",accepted>0?"已下令  "+accepted+" / "+q.sorties().length:
                q.action()==SUPPLY?"无法返航，检查基地和机组状态":"命令未执行，检查目标视野和任务状态");
        CHANNEL.send(PacketDistributor.PLAYER.with(()->player),new HeliSnapshot(result));
    }

    private static void point(CompoundTag tag,Vec3 at){tag.putDouble("x",at.x);tag.putDouble("z",at.z);}

    private static boolean apply(ServerLevel l,HeliRequest q,AirSupportSortie s,HeliPilot p,int slot){
        var m=p.mission;
        if(q.action()==FREE || q.action()==HOLD){m.hold=q.action()==HOLD;return true;}
        if(m.state!=HeliMission.STATION)return false;
        if(q.action()==SUPPLY)return m.start(l,p,s);
        if(q.action()==MOVE){
            if(Math.abs((long)q.x())>=27000000 || Math.abs((long)q.z())>=27000000)return false;
            Vec3 at=new Vec3(q.x(),p.location().y,q.z());
            if(at.distanceToSqr(p.location())>16384.*16384)return false;
            m.focus=null;p.target=null;p.air=null;
            m.leg=new HeliOrder(-200-l.getGameTime(),TacSense.v(at),"前往",slot,q.sorties().length,0,Double.NaN,34,Long.MAX_VALUE);
            return true;
        }
        if(q.action()!=FOCUS || q.target()<=0 && q.soldier()==null)return false;
        var own=p.location();
        var ship=com.yourname.radaraddon.vs2.VsPhysics.shipById(l,p.shipId);
        if(ship==null)return false;
        p.seen=HeliContacts.scan(l,p,ship,own);
        for(var g:p.seen){
            if(g.shipId!=q.target() || g.shipId==0 && !Objects.equals(g.player,q.soldier()))continue;
            if(!HeliContacts.clear(l,own,g))return false;
            m.leg=null;m.focus=g;p.target=g;p.los=true;
            return true;
        }
        return false;
    }
}
