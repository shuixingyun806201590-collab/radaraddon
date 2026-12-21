package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.ai.coordination.Participant;
import com.yourname.radaraddon.campaign.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.Consumer;

/** A squad has one owner of its members. Only walking groups can transfer into this ledger. */
public final class RemoteSquads {
    private final List<CompoundTag> rows=new ArrayList<>();
    // Sight is scoped to the observer, never serialized into the enemy's saved roster.
    private final Map<UUID,Map<Integer,Vec3>> sightings=new HashMap<>();
    private long sightTick=-1;
    public void load(CompoundTag t){
        rows.clear();sightings.clear();reports.clear();sightTick=-1;
        for(Tag v:t.getList("outside74",10)){
            var r=(CompoundTag)v;
            if(!r.getList("people",10).isEmpty()){
                rows.add(r);
                if(r.hasUUID("owner"))FriendRules.reserve(r.getInt("id"));else SiegeInfantry.reserve(r.getInt("id"));
            }
        }
    }
    public void write(CompoundTag t){
        ListTag out=new ListTag();
        for(var r:rows)out.add(r.copy());
        t.put("outside74",out);
    }
    private static String id(CompoundTag r){return (r.hasUUID("owner")?"F":"S")+r.getInt("id");}
    private static Vec3 pos(CompoundTag r){return new Vec3(r.getDouble("x"),r.getDouble("y"),r.getDouble("z"));}
    private static void at(CompoundTag r,Vec3 p){
        r.putDouble("x",p.x);r.putDouble("y",p.y);r.putDouble("z",p.z);
    }
    public int count(UUID owner,int town){
        int size=0;
        for(var r:rows)if(r.getInt("town")==town && (owner==null || r.hasUUID("owner") && owner.equals(r.getUUID("owner"))))
            size+=r.getList("people",10).size();
        return size;
    }
    public boolean report(Participant unit,CompoundTag row){
        for(var r:rows)if(r.hasUUID("owner") && r.getUUID("owner").equals(unit.owner()) && id(r).equals(unit.key())){
            double hp=0,stress=r.getDouble("pressure");
            for(var member:r.getList("people",10))hp+=((CompoundTag)member).getFloat("Health");
            String state=stress>=65?"压制":stress>=25?"紧张":"平静";
            String action=r.getBoolean("firing75")?"交战":r.contains("gx") &&
                    Math.hypot(r.getDouble("gx")-r.getDouble("x"),r.getDouble("gz")-r.getDouble("z"))>4?"行军":"驻守";
            if(r.contains("carrier76"))action=r.getBoolean("aboard76")?"搭载中":"等待接送";
            row.putString("activity","远距 · "+action+" · "+state);
            row.putString("detail",state+" · "+(int)Math.ceil(hp)+" HP · "+action);
            row.putString("state",row.getString("detail"));
            return true;
        }
        return false;
    }
    // Share only positions seen by a friendly ground observer, never an enemy destination.
    public void witnessed(long now,java.util.function.Predicate<UUID> allowed,java.util.function.BiConsumer<Integer,Vec3> sink){
        if(sightTick<0 || now<sightTick || now-sightTick>=20)return;
        sightings.forEach((owner,seen)->{if(allowed.test(owner))seen.forEach(sink);});
    }
    public void collect(Consumer<Participant> out){
        for(var r:rows)if(!r.getList("people",10).isEmpty())
            out.accept(new Participant(id(r),r.hasUUID("owner")?r.getUUID("owner"):null,r.getInt("town"),
                Participant.FOOT,r.getDouble("x"),r.getDouble("z"),r.getList("people",10).size(),true,true));
    }
    private static boolean near(ServerLevel l,Vec3 p,int range){
        return SoldierPlayers.nearXZ(l,p,range);
    }
    public void wave(ServerLevel l,int town,Vec3 from,Vec3 goal,SquadTemplate type){
        if(rows.size()>=96 || !l.getWorldBorder().isWithinBounds(BlockPos.containing(from)))return;
        var r=new CompoundTag();
        int number=SiegeInfantry.nextRemote();
        r.putInt("town",town);r.putInt("id",number);at(r,from);
        r.putDouble("gx",goal.x);r.putDouble("gz",goal.z);
        var team=new ListTag();int[] roster=type.roster(0);
        for(int n=0;n<roster.length;n++){
            var soldier=SoldierContent.SOLDIER.create(l);
            if(soldier==null)return;
            soldier.setKind(roster[n]);soldier.equip(type,n);soldier.dress(n,false,false);
            soldier.setCustomName(net.minecraft.network.chat.Component.literal(type.title+" · "+type.label(n,roster[n])));
            soldier.moveTo(from.x,from.y,from.z,0,0);
            var member=soldier.saveWithoutId(new CompoundTag());
            member.putInt("role74",roster[n]);member.putInt("index74",n);member.putInt("kit74",soldier.kit());team.add(member);
        }
        r.put("people",team);rows.add(r);
    }
    public void tally(ServerLevel l,int town,com.yourname.radaraddon.campaign.siege.SiegeSectors sectors,
                      com.yourname.radaraddon.campaign.siege.SiegeTally tally){
        for(var r:rows){
            if(r.contains("carrier76") || !r.hasUUID("owner") && r.getInt("town")!=town)continue;
            var p=pos(r);
            if(near(l,p,104))continue;
            int sector=sectors.at((int)Math.floor(p.x),(int)Math.floor(p.z));
            if(sector<0 || sector>=tally.players.length)continue;
            int size=r.getList("people",10).size();
            if(r.hasUUID("owner"))tally.players[sector]+=size;else tally.enemies[sector]+=size;
        }
    }
    private void transfer(ServerLevel l,List<SoldierMob> units){
        if(units.isEmpty() || units.size()>SoldierSquads.MAX || rows.size()>=96)return;
        SoldierMob first=units.get(0);
        boolean own=first instanceof FriendlySoldier;
        var r=new CompoundTag();
        r.putInt("id",first.squad());
        if(own)r.putUUID("owner",((FriendlySoldier)first).owner);
        r.putInt("town",own?-1:((SiegeSoldier)first).town);
        if(rows.stream().anyMatch(old->id(old).equals(id(r))))return;
        at(r,first.position());
        if(first.hasGoal()){r.putDouble("gx",first.goalX());r.putDouble("gz",first.goalZ());}
        var people=new ListTag();
        for(var m:units){
            if(m.isPassenger() || m.isVehicle() || !m.isAlive() || m.isRemoved() || m.hurtTime>0 || m.tickCount<60
                || m.distanceToSqr(first)>40*40 || near(l,m.position(),128) || m.isLeashed())return;
            if(m instanceof FriendlySoldier a && (a.busyTransport() || a.idle || a.paratrooper() || a.postGroup!=null))return;
            if(m instanceof SiegeSoldier e && (e.corps!=null || !CampaignCitySiege.running(l,CampaignSavedData.get(l),e.town)))return;
            var member=m.saveWithoutId(new CompoundTag());
            member.putInt("role74",m.roleId());member.putInt("index74",m.member());member.putInt("kit74",m.kit());
            if(!r.hasUUID("wounded") && m.getHealth()<m.getMaxHealth())r.putUUID("wounded",m.getUUID());
            people.add(member);
        }
        r.put("people",people);rows.add(r);
        for(var m:units)m.discard();
    }
    private void wake(ServerLevel l,CompoundTag r){
        var people=r.getList("people",10);
        Vec3 center=pos(r);
        boolean own=r.hasUUID("owner");
        // Do not wake over capacity into permanently idle units.
        if(own && FriendRules.room(FriendGroup.countOwner(r.getUUID("owner")),
                FriendGroup.countAll(),people.size())<people.size())return;
        int id=r.getInt("id");
        for(int n=people.size()-1;n>=0;n--){
            var tag=people.getCompound(n);
            if(!tag.hasUUID("UUID") || l.getEntity(tag.getUUID("UUID"))!=null)continue;
            SoldierMob unit=own?SoldierContent.FRIENDLY.create(l):SoldierContent.SOLDIER.create(l);
            if(unit==null)return;
            unit.load(tag);unit.setKind(tag.getInt("role74"));
            boolean safe=false;
            for(int j=0;j<16;j++){
                int x=(int)Math.floor(center.x)+(j%4-2)*2,z=(int)Math.floor(center.z)+(j/4-2)*2;
                var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
                if(chunk==null)continue;
                int y=1+chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
                var p=new BlockPos(x,y,z);
                if(!l.isPositionEntityTicking(p) || !l.getWorldBorder().isWithinBounds(p)
                        || !chunk.getBlockState(p.below()).isFaceSturdy(chunk,p.below(),net.minecraft.core.Direction.UP))continue;
                unit.moveTo(x+.5,y,z+.5,unit.getYRot(),0);
                if(l.noCollision(unit,unit.getBoundingBox()) && l.getEntities(unit,unit.getBoundingBox()).isEmpty()){safe=true;break;}
            }
            if(!safe)return;
            unit.setDeltaMovement(Vec3.ZERO);unit.fallDistance=0;
            if(unit instanceof SiegeSoldier s){
                s.town=r.getInt("town");s.squad=id;s.member=tag.getInt("index74");
                s.hasGoal=r.contains("gx");s.goalX=r.getDouble("gx");s.goalZ=r.getDouble("gz");
            }else if(unit instanceof FriendlySoldier s){
                s.remoteId=id;
                if(r.contains("gx")){s.hasGoal=true;s.goalX=r.getDouble("gx");s.goalZ=r.getDouble("gz");}
            }
            if(l.addFreshEntity(unit)){
                if(unit instanceof SiegeSoldier e)SiegeInfantry.resume(e);
                people.remove(n);
            }
        }
    }
    private static void hurt(ServerLevel l,CompoundTag r,double hit){
        int lost=RemoteRoster.hurt(r,hit,l.random::nextInt);
        if(r.hasUUID("owner"))for(int n=0;n<lost;n++)CounterRaid.casualty(l,pos(r));
    }
    private final BlastReceipts receipts=new BlastReceipts();
    public boolean blast(ServerLevel l,Vec3 center,double radius,UUID event,boolean primary){
        if(center==null || !Double.isFinite(center.lengthSqr()) || !Double.isFinite(radius) || radius<=0)return false;
        if(!receipts.accept(l.getGameTime(),event,center,primary))return false;
        boolean changed=FrontReserve.of(l).blast(center,radius);
        if(changed)CampaignSiegeData.get(l).setDirty();
        for(var r:rows){
            double gap=pos(r).distanceTo(center);
            if(gap<radius && !r.getBoolean("aboard76")){
                double loss=(radius-gap)*4;
                hurt(l,r,loss);
                r.putDouble("pressure",Math.min(100,r.getDouble("pressure")+1.7*loss));
                changed=true;
            }
        }
        return changed;
    }
    private static void release(CompoundTag r){
        if(r.getBoolean("aboard76"))r.putDouble("y",r.getDouble("ground76"));
        for(String key:List.of("carrier76","aboard76","hull76","stamp76","ground76","pickupX76","pickupZ76","until76","dropX76","dropZ76","return76","absent76"))
            r.remove(key);
    }
    public boolean onboard(String key){
        for(var r:rows)if(key.equals(id(r)) && r.contains("carrier76"))return true;
        return false;
    }
    public boolean hasCargo(String key,UUID owner){
        for(var row:rows)if(key.equals(row.getString("carrier76")) && row.hasUUID("owner") && owner.equals(row.getUUID("owner")))return true;
        return false;
    }
    public boolean cancelLift(ServerLevel l,UUID owner,String key){
        boolean changed=false;
        for(var r:rows)if(key.equals(r.getString("carrier76")) && key.startsWith("R")
                && r.hasUUID("owner") && owner.equals(r.getUUID("owner"))){
            release(r);r.putDouble("y",RemoteVehicle.surface(l,pos(r)));changed=true;
        }
        return changed;
    }
    public boolean dismount(UUID owner,Set<String> keys){
        boolean any=false;
        for(var row:rows)if(keys.contains(id(row)) && row.hasUUID("owner") && owner.equals(row.getUUID("owner"))
                && row.getString("carrier76").startsWith("T")){
            release(row);any=true;
        }
        return any;
    }
    // Null delegates to physical boarding. A mixed manifest must never be submitted twice.
    public String transport(net.minecraft.server.level.ServerPlayer p,String key,String op,Set<String> selected,
                            double x,double z,boolean append){
        if(key==null || rows.isEmpty())return null;
        var l=p.serverLevel();
        var cargo=new ArrayList<CompoundTag>();
        var group=new ArrayList<CompoundTag>();
        for(var r:rows){
            if(!r.hasUUID("owner") || !p.getUUID().equals(r.getUUID("owner")))continue;
            if(selected.contains(id(r)))group.add(r);
            if(key.equals(r.getString("carrier76")))cargo.add(r);
        }
        if(group.isEmpty() && cargo.isEmpty())return null;
        if(append)return "§e远距接送请单独下达指令";
        if(!p.isAlive() || p.isSpectator())return "§e当前无法指挥";
        if(op.equals("unload") && (!Double.isFinite(x+z) || Math.hypot(x-p.getX(),z-p.getZ())>8192
                || !l.getWorldBorder().isWithinBounds(BlockPos.containing(x,0,z))))return "§e落点超出范围";
        var v=RemoteVehicle.collect(l,CampaignSavedData.get(l)).get(key);
        if(v==null || !p.getUUID().equals(v.owner))return "§e载具已离线";
        boolean air=v.type==RemoteBattle.LIFT;
        if(!air && v.type!=RemoteBattle.TANK)return "§e请选择运输载具";
        if(!cargo.isEmpty()){
            if(!air || !selected.isEmpty() || !op.equals("unload"))return "§e请先单独指定卸载位置";
            for(var r:cargo)if(!v.matches(r))return "§e载具已经变化";
            if(cargo.stream().allMatch(r->r.getBoolean("aboard76"))){
                String reply=v.move(p,x,z);
                if(!reply.startsWith("§a"))return reply;
                for(var r:cargo)r.putBoolean("return76",true);
            }
            for(var r:cargo){
                r.putDouble("dropX76",x);r.putDouble("dropZ76",z);
                r.putLong("until76",l.getGameTime()+12000);
            }
            return "§a已指定远距卸载点";
        }
        if(group.size()!=selected.size())return "§e请将远距和实体步兵分开下令";
        if(group.isEmpty())return null;
        int count=0;
        Vec3 center=pos(group.get(0));
        for(var r:group){
            if(r.contains("carrier76"))return "§e班组正在接送";
            if(pos(r).distanceToSqr(center)>24*24)return "§e请先让步兵在 24 格内集结";
            count+=r.getList("people",10).size();
        }
        if(count<1 || count>(air?6:5))return "§e运输机最多 6 人，远距车辆一次搭载 5 人";
        if(air){
            if(AirTaxi.extending(v.flight))return "§e运输机正在接送";
            String reply=v.move(p,center.x,center.z);
            if(!reply.startsWith("§a"))return reply;
        }else if(Math.hypot(v.pos.x-center.x,v.pos.z-center.z)>32)return "§e地面载具请先靠近到 32 格内";
        for(var r:group){
            r.putString("carrier76",key);r.putLong("stamp76",v.stamp());r.putLong("hull76",v.hull);
            r.putDouble("pickupX76",center.x);r.putDouble("pickupZ76",center.z);
            r.putDouble("ground76",pos(r).y);r.putLong("until76",l.getGameTime()+12000);
            r.remove("gx");r.remove("gz");r.remove("radio76");r.putBoolean("firing75",false);
            if(air && op.equals("unload")){r.putDouble("dropX76",x);r.putDouble("dropZ76",z);}
            if(!air){r.putBoolean("aboard76",true);at(r,v.pos);}
        }
        return air?"§aCH-53 已前往接人":"§a远距班组已乘车";
    }
    private void localPickup(ServerLevel l,RemoteVehicle v,CompoundTag first){
        Set<UUID> people=new LinkedHashSet<>();
        Vec3 drop=first.contains("dropX76")?new Vec3(first.getDouble("dropX76"),0,first.getDouble("dropZ76")):null;
        for(var row:rows)if(v.matches(row) && !row.getBoolean("aboard76")){
            var tags=row.getList("people",10);
            var ids=new HashSet<UUID>();
            for(int j=0;j<tags.size();j++)if(tags.getCompound(j).hasUUID("UUID"))ids.add(tags.getCompound(j).getUUID("UUID"));
            release(row);
            wake(l,row);
            // Partial materialization leaves unsummoned members in the ledger, never on the manifest.
            for(int j=0;j<tags.size();j++)if(tags.getCompound(j).hasUUID("UUID"))ids.remove(tags.getCompound(j).getUUID("UUID"));
            people.addAll(ids);
        }
        if(!AirTaxi.resume(l,v.flight,people,drop)){
            var owner=l.getServer().getPlayerList().getPlayer(v.owner);
            if(owner!=null)owner.sendSystemMessage(net.minecraft.network.chat.Component.literal("§e接人点已进入实体范围，未能接续，请重新下达登机指令"));
        }
    }
    private void transportTick(ServerLevel l,Map<String,RemoteVehicle> vehicles){
        long now=l.getGameTime();
        var moved=new HashSet<String>();
        // Test every pickup before moving any of its groups across the boarding boundary.
        for(var r:rows)if(r.contains("carrier76") && !r.getBoolean("aboard76") && near(l,pos(r),104)){
            var vehicle=vehicles.get(r.getString("carrier76"));
            if(vehicle!=null && vehicle.matches(r) && now<r.getLong("until76"))localPickup(l,vehicle,r);
        }
        for(var r:rows){
            if(!r.contains("carrier76"))continue;
            var v=vehicles.get(r.getString("carrier76"));
            if(now>=r.getLong("until76") || v!=null && !v.matches(r)){release(r);continue;}
            if(v==null){
                int absent=r.getInt("absent76")+1;
                if(absent>10)release(r);else r.putInt("absent76",absent);
                continue;
            }
            r.remove("absent76");
            if(!r.getBoolean("aboard76")){
                if(Math.hypot(v.pos.x-r.getDouble("pickupX76"),v.pos.z-r.getDouble("pickupZ76"))>36)continue;
                r.putBoolean("aboard76",true);
            }
            at(r,v.pos);
            if(r.contains("dropX76")){
                double x=r.getDouble("dropX76"),z=r.getDouble("dropZ76");
                if(Math.hypot(v.pos.x-x,v.pos.z-z)<=28){
                    at(r,new Vec3(x,r.getDouble("ground76"),z));release(r);r.putDouble("y",RemoteVehicle.surface(l,pos(r)));continue;
                }
                if(!r.getBoolean("return76") && moved.add(v.key)){
                    var p=l.getServer().getPlayerList().getPlayer(v.owner);
                    if(p!=null && p.serverLevel()==l && v.move(p,x,z).startsWith("§a"))
                        for(var group:rows)if(v.matches(group))group.putBoolean("return76",true);
                }
            }
        }
    }
    private RemoteBattle sample(CompoundTag row){
        var people=row.getList("people",10);
        int[] roles=new int[people.size()],kits=new int[people.size()];
        for(int j=0;j<people.size();j++){
            var member=people.getCompound(j);
            roles[j]=member.getInt("role74");kits[j]=member.getInt("kit74");
        }
        Vec3 p=pos(row);
        return new RemoteBattle(id(row),row.hasUUID("owner")?row.getUUID("owner"):null,RemoteBattle.FOOT,
                false,p.x,p.y,p.z,true,row.getDouble("pressure"),roles,kits);
    }
    private void advance(ServerLevel l,CompoundTag r,RemoteBattle frame){
        Vec3 p=pos(r);
        var goal=RegionOrders.location(l,id(r),p.y);
        if(goal!=null){
            r.putDouble("gx",goal.x);r.putDouble("gz",goal.z);r.putBoolean("radio76",true);
        }else if(r.getBoolean("radio76")){
            r.remove("gx");r.remove("gz");r.remove("radio76");
        }
        r.putBoolean("firing75",frame.fired);
        r.putDouble("pressure",RemoteBattle.stress(frame.pressure,frame.loss));
        if(frame.loss>0)hurt(l,r,frame.loss);
        if(!r.contains("carrier76") && r.contains("gx") && (!frame.fired || goal!=null) && !r.getList("people",10).isEmpty()){
            Vec3 delta=new Vec3(r.getDouble("gx")-p.x,0,r.getDouble("gz")-p.z);
            Vec3 next=p.add(delta.normalize().scale(Math.min(3,delta.length())));
            if(l.getWorldBorder().isWithinBounds(BlockPos.containing(next)))at(r,new Vec3(next.x,RemoteVehicle.surface(l,next),next.z));
        }
    }
    private final Map<String,String> reports=new HashMap<>();
    public void vehicleReport(String key,CompoundTag row){
        var state=reports.get(key);
        if(state!=null){
            row.putString("state",state+" · "+row.getString("state"));
            row.putString("activity",state);
        }
    }
    private void encounter(ServerLevel l,CampaignSavedData campaign,Map<String,RemoteVehicle> vehicles){
        var foot=new LinkedHashMap<String,CompoundTag>();
        var frames=new ArrayList<RemoteBattle>();
        for(var r:rows){
            if(r.getList("people",10).isEmpty() || r.getBoolean("aboard76"))continue;
            if(!r.hasUUID("owner") && !CampaignCitySiege.running(l,campaign,r.getInt("town"))){
                r.remove("people");continue;
            }
            if(near(l,pos(r),104)){if(r.contains("carrier76"))release(r);wake(l,r);continue;}
            if(foot.putIfAbsent(id(r),r)==null)frames.add(sample(r));
        }
        for(var v:vehicles.values())if(!near(l,v.pos,104)){
            var frame=v.sample(l.getGameTime());
            var order=frame.owner==null?null:RegionOrders.location(l,v.key,v.pos.y);
            if(order!=null)frame.objective(order.x,order.z);
            frames.add(frame);
        }
        int firstPost=frames.size();
        var posts=FrontReserve.of(l);
        posts.sample(frames);
        RemoteBattle.resolve(frames,(observer,enemy)->{
            var seen=sightings.computeIfAbsent(observer.owner,ignored->new LinkedHashMap<>());
            if(seen.size()>=64)return;
            int key=enemy.type==RemoteBattle.FOOT?Integer.parseInt(enemy.key.substring(1)):
                    Integer.MIN_VALUE | (enemy.type<<26) | (enemy.key.hashCode()&0x03ffffff);
            seen.computeIfAbsent(key,ignored->new Vec3(enemy.x,enemy.y,enemy.z));
        });
        posts.apply(frames,firstPost);
        for(int i=0;i<firstPost;i++){
            var f=frames.get(i);
            if(f.type==RemoteBattle.FOOT)advance(l,foot.get(f.key),f);
            else{
                var v=vehicles.get(f.key);
                v.apply(l,campaign,f);
                if(f.owner!=null){
                    String state=f.fired?"交战":f.loss>0?"受击":f.seen>=0?"发现敌军":"机动";
                    reports.put(f.key,"远距 · "+state);
                }
            }
        }
    }
    public boolean tick(ServerLevel l,boolean enabled){
        sightings.clear();reports.clear();sightTick=-1;
        if(SoldierPlayers.of(l).isEmpty())return false;
        var campaign=CampaignSavedData.get(l);
        if(campaign.paused)return false;
        if(!enabled || !campaign.enabled){
            // Disabling coordination must not strand a previously parked group.
            boolean changed=false;
            for(var r:rows)if(r.contains("carrier76")){release(r);changed=true;}
            for(var r:rows)if(near(l,pos(r),104)){
                int n=r.getList("people",10).size();
                wake(l,r);
                changed|=r.getList("people",10).size()!=n;
            }
            rows.removeIf(r->r.getList("people",10).isEmpty());
            return changed;
        }
        Map<String,List<SoldierMob>> candidates=new LinkedHashMap<>();
        for(var s:FriendGroup.all(l))if(s.postGroup==null && s.owner!=null && s.squadData!=null)
            candidates.computeIfAbsent("F"+s.squad,k->new ArrayList<>()).add(s);
        for(var s:SiegeInfantry.everyone())if(s.level()==l && s.town>=0 && s.town<64)
            candidates.computeIfAbsent("S"+s.squad,k->new ArrayList<>()).add(s);
        int before=rows.size();
        for(var group:candidates.values())if(rows.size()<before+2)transfer(l,group);
        sightTick=l.getGameTime();
        var vehicles=RemoteVehicle.collect(l,campaign);
        transportTick(l,vehicles);
        encounter(l,campaign,vehicles);
        var riders=new HashMap<String,Integer>();
        for(var r:rows)if(r.contains("carrier76")){
            String key=r.getString("carrier76");
            if(r.getBoolean("aboard76"))riders.merge(key,r.getList("people",10).size(),Integer::sum);
            else reports.put(key,"远距 · 接人");
        }
        riders.forEach((key,count)->reports.put(key,"远距 · 搭载 "+count+" 人"));
        rows.removeIf(r->r.getList("people",10).isEmpty());
        return before!=0 || !rows.isEmpty();
    }
}
