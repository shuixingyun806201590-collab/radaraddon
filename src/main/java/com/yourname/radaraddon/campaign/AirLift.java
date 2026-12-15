package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.Participant;
import com.yourname.radaraddon.ai.tac.*;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** A lift belongs to one radio hull. Passenger entities always stay in the world. */
final class AirLift {
    private final long sid;
    private final Map<UUID,DeckSeat> seats=new LinkedHashMap<>();
    private final Map<UUID,DeckSpot> queue=new LinkedHashMap<>();
    private long task=Long.MIN_VALUE,since,boarding=-1,search;
    private int probe;
    private int cursor;
    private long blockedSince=-1;
    boolean ropeStop;
    void resetSearch(){probe=cursor=0;ropeStop=false;blockedSince=-1;}
    int radius(){return (int)distance(cursor<17?cursor:cursor-17);}
    private static double distance(int n){
        return n==0?0:n<=8?4:n<=16?8:Math.sqrt(64+16.0*(n-16));
    }

    // Try a small landing area first, then the original site from the rope. Beyond it each
    // candidate gets both checks before increasing distance. Never restart an exhausted ring.
    TacV findStop(ServerLevel l,Object ship,TacV goal,boolean ropes,MarchWindow window,long now){
        Vec3 pos=VsPhysics.worldPos(ship),deck=VsPhysics.pointToWorld(ship,Vec3.atBottomCenterOf(origin),false);
        if(pos==null || deck==null)return null;
        for(int batch=0;batch<4;batch++){
            boolean local=cursor<17;
            int n=cursor<17?cursor:cursor-17;
            if(!ropes && cursor>=17 && cursor<34){cursor=34;n=17;}
            double angle=n*2.3999632297,r=distance(n);
            int x=(int)Math.floor(goal.x+r*Math.cos(angle)),z=(int)Math.floor(goal.z+r*Math.sin(angle));
            BlockPos centre=new BlockPos(x,0,z);
            if(!l.getWorldBorder().isWithinBounds(centre)){cursor++;continue;}
            boolean loaded=true;
            for(int a=-24;a<=24;a+=16)for(int b=-24;b<=24;b+=16){
                BlockPos col=new BlockPos(x+a,0,z+b);
                if(!CampaignChunks.loaded(l,col)){
                    window.request(l,x+a,z+b);loaded=false;
                }
            }
            if(!loaded){
                if(blockedSince<0)blockedSince=now;
                if(now-blockedSince<100)return null;
            }
            blockedSince=-1;
            boolean ropeOnly=cursor>=17 && cursor<34;
            cursor++;
            if(!loaded)continue;
            int h=l.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
            if(h<=l.getMinBuildHeight() || CrewSeats.stand(l,x+.5,h,z+.5)==null)continue;
            int top=h;
            boolean land=!ropeOnly,hover=ropes && !local;
            // Flat support is needed under the cabin. The outer rotor disc needs obstacle
            // clearance, not a solid 33 x 33 square of level ground.
            for(int a=-15;a<=15 && (land || hover);a++)for(int b=-15;b<=15;b++){
                int d=a*a+b*b;
                if(d>225)continue;
                int y=l.getHeight(Heightmap.Types.MOTION_BLOCKING,x+a,z+b);
                if(y>h+2 || d<=121 && y>h || d<=36 && y<h-1)land=false;
                if(y>h+23)hover=false;
                top=Math.max(top,y);
                if(!land && !hover)break;
            }
            if(!land && !hover)continue;
            // Check the long tail against the current yaw. Recheck on final approach.
            if(land && !tailClear(l,ship,pos,x,z,h))land=false;
            if(!land){
                if(!hover || !tailClear(l,ship,pos,x,z,Math.max(h+14,top+3)))continue;
            }
            ropeStop=!land;
            double y=land?h+.55:Math.max(h+14,top+3);
            return new TacV(x+.5,Math.max(h+1.0,y+pos.y-deck.y),z+.5);
        }
        return null;
    }
    boolean tailClear(ServerLevel l,Object ship,Vec3 pos,int x,int z,double deckY){
        for(int back=10;back<=21;back++)for(int side=-3;side<=3;side++){
            Vec3 local=VsPhysics.pointToWorld(ship,Vec3.atBottomCenterOf(origin.offset(side,0,-back)),false);
            if(local==null)return false;
            BlockPos col=BlockPos.containing(x+.5+local.x-pos.x,0,z+.5+local.z-pos.z);
            if(!l.getWorldBorder().isWithinBounds(col) || !CampaignChunks.loaded(l,col) ||
                l.getHeight(Heightmap.Types.MOTION_BLOCKING,col.getX(),col.getZ())>deckY+1)return false;
        }
        return true;
    }

    private boolean pickup,done,ropesOut,landOnly;
    private long deployedAt;
    private void stow(ServerLevel l,Object body){
        if(ropesOut)CabinRopes.deploy(l,body,origin,false);
        ropesOut=false;
    }
    private TacV goal,pad,previousPad;
    private long releaseAt=-1;
    BlockPos origin;
    AirLift(long sid){this.sid=sid;}
    boolean busy(){return pickup || !seats.isEmpty();}
    String state(){return releaseAt>=0?"下机 "+seats.size():pickup?"接人 "+seats.size()+"/"+(seats.size()+queue.size()):"空运 "+seats.size()+"/6";}

    static Vec3 step(ServerLevel l,Vec3 top,Vec3 out,LivingEntity s,boolean exit){
        for(int n=0;n<(exit?24:5);n++){
            double offset=n<8?0:n<16?1.25:-1.25;
            Vec3 p=top.add(out.scale(4.7+(n%8)*.6)).add(new Vec3(-out.z*offset,0,out.x*offset));
            Vec3 feet=CrewSeats.stand(l,p.x,top.y-2,p.z);
            if(feet==null && exit)feet=CabinRopes.stepSurface(l,p);
            if(feet==null || feet.y>top.y+.5 || feet.y<top.y-4.5 || !l.getWorldBorder().isWithinBounds(BlockPos.containing(feet)))continue;
            var box=DeckSpot.space(feet);
            if(l.noCollision(s,box) && (!exit || l.getEntities(s,box,e->e instanceof LivingEntity).isEmpty()))return feet;
        }
        return null;
    }

    // ch53-lift has six open rows on the +X side. Origin is the schematic block, five behind ai_flight.
    DeckSpot seat(ServerLevel l,Object body,int row){
        if(!(VsPhysics.shipLevel(l,body) instanceof ServerLevel yard))return null;
        BlockPos floor=origin.offset(0,-1,-1-row);
        var base=LoadedBlocks.state(yard,floor);
        if(base==null || base.getCollisionShape(yard,floor).isEmpty() || VsPhysics.shipId(VsPhysics.shipAt(yard,floor))!=sid)return null;
        for(int x=0;x<=3;x++)for(int y=1;y<=2;y++){
            BlockPos p=floor.offset(x,y,0);
            var st=LoadedBlocks.state(yard,p);
            if(st==null || !st.getCollisionShape(yard,p).isEmpty())return null;
        }
        return new DeckSpot(floor,Direction.EAST);
    }
    // Only the open six-row cabin counts. VS ships rotate independently of the world.
    boolean inCabin(Object body,net.minecraft.server.level.ServerPlayer player,boolean standing){
        if(player==null || player.isSpectator() || !player.isAlive() || player.isPassenger() || origin==null)return false;
        Vec3 local=VsPhysics.pointToLocal(body,player.position(),false);
        if(local==null)return false;
        double x=local.x-origin.getX(),y=local.y-origin.getY(),z=local.z-origin.getZ();
        if(!standing)return x>=-1 && x<4 && z>=-6.3 && z<.3 && y>-.4 && y<2;
        if(!(x>=-.8 && x<2.75 && z>=-5.9 && z<-.1 && Math.abs(y)<=.18) || !player.onGround())return false;
        Object contact=VsPhysics.entityShip(player);
        if(contact!=null && VsPhysics.shipId(contact)!=sid)return false;
        if(!(VsPhysics.shipLevel(player.serverLevel(),body) instanceof ServerLevel yard))return false;
        BlockPos floor=origin.offset((int)Math.floor(x),-1,(int)Math.floor(z));
        var deck=LoadedBlocks.state(yard,floor);
        return deck!=null && !deck.getCollisionShape(yard,floor).isEmpty() &&
            VsPhysics.shipId(VsPhysics.shipAt(yard,floor))==sid;
    }
    TacV findPad(ServerLevel l,Object body,TacV at){
        return findPad(l,body,at,1.28);
    }
    TacV findPad(ServerLevel l,Object body,TacV at,double clearance){
        Vec3 pos=VsPhysics.worldPos(body),deck=VsPhysics.pointToWorld(body,Vec3.atBottomCenterOf(origin),false);
        if(pos==null || deck==null)return null;
        for(int n=0;n<4;n++){
            int i=probe++%225;
            double angle=i*2.399963, r=i==0?0:7*Math.sqrt(i);
            int x=(int)Math.floor(at.x+r*Math.cos(angle)),z=(int)Math.floor(at.z+r*Math.sin(angle));
            int low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;
            boolean ok=true;
            for(int a=-16;a<=16 && ok;a+=4)for(int b=-16;b<=16;b+=4){
                BlockPos col=new BlockPos(x+a,0,z+b);
                if(!l.getWorldBorder().isWithinBounds(col) || !CampaignChunks.loaded(l,col)){ok=false;break;}
                int h=l.getHeight(Heightmap.Types.MOTION_BLOCKING,x+a,z+b);
                low=Math.min(low,h);high=Math.max(high,h);
                if(high-low>1 || CrewSeats.stand(l,x+a+.5,h,z+b+.5)==null){ok=false;break;}
            }
            // Densely verify the final footprint after cheap coarse rejection.
            if(!ok || low<=l.getMinBuildHeight())continue;
            for(int a=-15;a<=15 && ok;a++)for(int b=-15;b<=15;b++){
                if(a*a+b*b>225)continue;
                int h=l.getHeight(Heightmap.Types.MOTION_BLOCKING,x+a,z+b);
                if(h>high || h<high-1){ok=false;break;}
            }
            if(ok)return new TacV(x+.5,high+clearance+pos.y-deck.y,z+.5);
        }
        return null;
    }
    HeliOrder update(ServerLevel l,HeliPilot pilot,HeliOrder order,TacV at,List<Participant> group,Set<UUID> reserved,boolean cancel){
        long now=l.getGameTime();
        seats.entrySet().removeIf(e->!e.getValue().isAlive() || !e.getValue().isVehicle());
        pilot.occupied(!seats.isEmpty());
        Object body=VsPhysics.loadedShipById(l,sid);
        if(body==null)return order;
        if(origin==null){
            BlockPos block=TaovAirFlightBridge.flightBlock(l,body);
            if(block==null)return order;
            origin=block.north(5);
        }
        if(task!=order.id() && seats.values().stream().noneMatch(DeckSeat::onLine)){
            stow(l,body);
            landOnly=cancel;
            task=order.id();since=now;boarding=releaseAt=-1;done=false;pickup=false;queue.clear();pad=null;probe=0;
            goal=order.point();
            if(!cancel && seats.isEmpty() && goal.sub(at).flat().len()>=100){
                List<FriendlySoldier> walkers=new ArrayList<>();
                for(Participant p:group)if(p.type()==Participant.FOOT)for(var s:RegionSquads.members(l,p))
                    if(!s.isPassenger() && !reserved.contains(s.getUUID()))walkers.add(s);
                walkers.sort(Comparator.comparingDouble(s->Math.hypot(s.getX()-at.x,s.getZ()-at.z)));
                if(!walkers.isEmpty()){
                    var first=walkers.get(0);
                    TacV start=new TacV(first.getX(),0,first.getZ());
                    int row=0;
                    for(var s:walkers){
                        if(s.distanceToSqr(first)>42*42)continue;
                        DeckSpot spot=null;
                        while(spot==null && row<6)spot=seat(l,body,row++);
                        if(spot==null)break;
                        queue.put(s.getUUID(),spot);
                    }
                    if(!queue.isEmpty()){goal=start;pickup=true;}
                }
            }
        }
        reserved.addAll(seats.keySet());
        if(done || !busy()){stow(l,body);return order;}
        if(pickup && now-since>2400)queue.clear();
        if(pad==null && !pickup && probe>=225 && previousPad!=null){
            // If the destination is all water or roofs, bring the riders back to their last dry stop.
            goal=previousPad;probe=0;
        }
        if(pad==null && goal.sub(at).flat().len()<80 && now>=search){
            pad=findPad(l,body,goal);search=now+10;
        }
        TacV target=pad==null?goal:pad;
        boolean rappel=!pickup && !landOnly && pad!=null;
        double padHeight=pad==null?Double.NaN:pad.y+(rappel?16:0);
        // Do not unload at the aircraft's initial hover if we have yet to find a pad.
        long leg=task^(pickup?0x10000000L:rappel?0x30000000L:0x20000000L);
        boolean landed=pad!=null && pilot.settled(leg) && at.sub(pad).flat().len()<2;
        boolean collecting=pickup;
        if(pickup){
            if(landed && boarding<0){boarding=now;previousPad=pad;}
            if(boarding>=0 && now-boarding>360)queue.clear();
            Set<UUID> eligible=new HashSet<>();
            for(Participant p:group)if(p.type()==Participant.FOOT)
                for(var s:RegionSquads.members(l,p))eligible.add(s.getUUID());
            for(var it=queue.entrySet().iterator();it.hasNext();){
                var e=it.next();
                if(!eligible.contains(e.getKey()) || !(l.getEntity(e.getKey()) instanceof FriendlySoldier s) ||
                    s.isPassenger() || !reserved.add(e.getKey())){it.remove();continue;}
                if(!landed){s.march(s.position(),now+12,true);continue;}
                DeckSpot spot=e.getValue();
                Vec3 top=spot.top(body),out=spot.normal(body);
                Vec3 step=step(l,top,out,s,false);
                if(step==null){it.remove();continue;}
                s.march(step,now+12,true);
                if(s.distanceToSqr(step)>2.25 || !l.getEntities(s,DeckSpot.space(top),v->v instanceof DeckSeat).isEmpty())continue;
                DeckSeat seat=DeckSeat.boardCabin(l,sid,spot,s,step);
                if(seat!=null)seats.put(s.getUUID(),seat);
                it.remove();
            }
            if(queue.isEmpty() && seats.values().stream().allMatch(DeckSeat::seated)){
                pickup=false;goal=order.point();pad=null;probe=0;
                if(seats.isEmpty())done=true;
            }
        }
        pilot.occupied(!seats.isEmpty());
        if(rappel && landed && !ropesOut){
            CabinRopes.deploy(l,body,origin,true);
            deployedAt=now;ropesOut=true;
        }
        if(rappel && ropesOut && landed && now-deployedAt>=10){
            int[] orderInLane={0,0};
            boolean airborne=false;
            for(DeckSeat seat:seats.values()){
                if(seat.onLine()){airborne=true;continue;}
                if(!(seat.getFirstPassenger() instanceof LivingEntity s))continue;
                int lane=seat.lane(origin);
                BlockPos anchor=CabinRopes.anchor(origin,lane);
                if(CabinRopes.feet(l,CabinRopes.line(l,body,anchor),s)==null)continue;
                seat.rappel(anchor,now+orderInLane[lane]++*24);
                airborne=true;
            }
            if(!airborne && now-deployedAt>35){landOnly=true;stow(l,body);}
        }
        if(!pickup && !rappel && landed && pad!=null){
            if(releaseAt<0)releaseAt=now;
            if(now-releaseAt>120 && seats.values().stream().noneMatch(DeckSeat::descending)){
                pad=null;releaseAt=-1;
            }
        }
        for(DeckSeat seat:seats.values()){
            if(!pickup && !rappel && landed && pad!=null || seat.descending())seat.release();
            else seat.renew();
        }
        return new HeliOrder(leg,target,collecting?"接人":"送达",0,1,0,padHeight,26,now+35);
    }
}
