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
    public void load(CompoundTag t){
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
            row.putString("activity","远距 · "+action+" · "+state);
            row.putString("detail",state+" · "+(int)Math.ceil(hp)+" HP · "+action);
            row.putString("state",row.getString("detail"));
            return true;
        }
        return false;
    }
    // Only share an enemy location after a participating virtual squad independently
    // observed it. Never query unloaded terrain or send the enemy's destination.
    public void witnessed(long now,java.util.function.Predicate<UUID> allowed,java.util.function.BiConsumer<Integer,Vec3> sink){
        for(var r:rows)if(!r.hasUUID("owner") && r.hasUUID("seenBy75") && r.contains("seenAt75")
                && now>=r.getLong("seenAt75") && now-r.getLong("seenAt75")<20 && allowed.test(r.getUUID("seenBy75")))
            sink.accept(r.getInt("id"),new Vec3(r.getDouble("seenX75"),r.getDouble("seenY75"),r.getDouble("seenZ75")));
    }
    public void collect(Consumer<Participant> out){
        for(var r:rows)if(!r.getList("people",10).isEmpty())
            out.accept(new Participant(id(r),r.hasUUID("owner")?r.getUUID("owner"):null,r.getInt("town"),
                Participant.FOOT,r.getDouble("x"),r.getDouble("z"),r.getList("people",10).size(),true,true));
    }
    private static boolean near(ServerLevel l,Vec3 p,int range){
        for(var viewer:l.players()){
            var at=CampaignIntel.playerPos(viewer);
            if(at!=null && Math.hypot(at.x-p.x,at.z-p.z)<range)return true;
        }
        return false;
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
            if(!r.hasUUID("owner") && r.getInt("town")!=town)continue;
            var p=pos(r);
            if(near(l,p,104))continue;
            int sector=sectors.at((int)Math.floor(p.x),(int)Math.floor(p.z));
            if(sector<0 || sector>=tally.players.length)continue;
            int size=r.getList("people",10).size();
            if(r.hasUUID("owner"))tally.players[sector]+=size;else tally.enemies[sector]+=size;
        }
    }
    private void transfer(ServerLevel l,List<SoldierMob> units){
        if(units.isEmpty() || units.size()>5 || rows.size()>=96)return;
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
            people.add(member);
        }
        r.put("people",people);rows.add(r);
        for(var m:units)m.discard();
    }
    private void wake(ServerLevel l,CompoundTag r){
        var people=r.getList("people",10);
        Vec3 center=pos(r);
        boolean own=r.hasUUID("owner");
        if(own && FriendGroup.countOwner(r.getUUID("owner"))+people.size()>FriendRules.PER_OWNER)return;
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
        var team=r.getList("people",10);
        while(hit>0 && !team.isEmpty()){
            // Preserve a single wounded survivor across successive hits. The next
            // casualty is random only after the current wound has been resolved.
            int i=l.random.nextInt(team.size());
            if(r.hasUUID("wounded"))for(int n=0;n<team.size();n++){
                var member=team.getCompound(n);
                if(member.hasUUID("UUID") && member.getUUID("UUID").equals(r.getUUID("wounded"))){i=n;break;}
            }
            var m=team.getCompound(i);
            float hp=m.getFloat("Health");
            if(hp>hit){
                m.putFloat("Health",(float)(hp-hit));
                if(m.hasUUID("UUID"))r.putUUID("wounded",m.getUUID("UUID"));
                return;
            }
            r.remove("wounded");
            hit-=Math.max(0,hp);team.remove(i);
            if(r.hasUUID("owner"))CounterRaid.casualty(l,pos(r));
        }
    }
    public void blast(ServerLevel l,Vec3 center,double radius){
        if(!Double.isFinite(radius) || radius<=0)return;
        for(var r:rows){
            double gap=pos(r).distanceTo(center);
            if(gap<radius)hurt(l,r,(radius-gap)*4);
        }
    }
    private static double output(CompoundTag r,double d){
        double total=0;
        for(Tag v:r.getList("people",10)){
            CompoundTag m=(CompoundTag)v;
            total+=RemoteRules.strength(m.getInt("role74"),m.getInt("kit74"),d);
        }
        return total*RemoteRules.readiness(r.getDouble("pressure"));
    }
    private void step(ServerLevel l,CompoundTag r,Map<CompoundTag,Double> hits){
        Vec3 p=pos(r);
        var goal=RegionOrders.location(l,id(r),p.y);
        if(goal!=null){r.putDouble("gx",goal.x);r.putDouble("gz",goal.z);}
        CompoundTag enemy=null;double range=251;
        for(var o:rows)if(o.hasUUID("owner")!=r.hasUUID("owner") && !o.getList("people",10).isEmpty()){
            double gap=p.distanceTo(pos(o));if(gap<range){range=gap;enemy=o;}
        }
        double power=enemy==null?0:output(r,range);
        r.putBoolean("firing75",power>0);
        if(power>0){
            hits.merge(enemy,power,Double::sum);
            if(r.hasUUID("owner") && range<=192){
                Vec3 seen=pos(enemy);
                enemy.putUUID("seenBy75",r.getUUID("owner"));
                enemy.putLong("seenAt75",l.getGameTime());
                enemy.putDouble("seenX75",seen.x);
                enemy.putDouble("seenY75",seen.y);
                enemy.putDouble("seenZ75",seen.z);
            }
        }
        if(r.contains("gx") && (power==0 || range>65)){
            Vec3 delta=new Vec3(r.getDouble("gx")-p.x,0,r.getDouble("gz")-p.z);
            Vec3 next=p.add(delta.normalize().scale(Math.min(3,delta.length())));
            if(l.getWorldBorder().isWithinBounds(BlockPos.containing(next)))at(r,next);
        }
    }
    private void vehicles(ServerLevel l,Map<CompoundTag,Double> hits){
        var campaign=CampaignSavedData.get(l);
        if(!campaign.enabled || campaign.paused)return;
        for(var u:new ArrayList<>(campaign.units.values())){
            if(!u.alive() || u.shipId>0 || !"VIRTUAL".equals(u.representation)
                    || u.kind!=CampaignKind.T72 && u.kind!=CampaignKind.HELI || near(l,u.pos,104))continue;
            boolean heli=u.kind==CampaignKind.HELI;
            double range=heli?240:155;
            CompoundTag victim=null;
            for(var r:rows)if(r.hasUUID("owner") && !r.getList("people",10).isEmpty()){
                double gap=u.pos.distanceTo(pos(r));if(gap<range){range=gap;victim=r;}
            }
            if(victim==null || near(l,pos(victim),104))continue;
            double loss=0;
            for(var item:victim.getList("people",10)){
                var m=(CompoundTag)item;
                int role=m.getInt("role74");
                if(heli && SoldierKind.antiAir(role))loss+=15;
                if(!heli && SoldierKind.antiArmor(role)){
                    if(m.getInt("kit74")==4)loss+=21;else if(range<=90)loss+=11;
                }
            }
            if(loss>0)CampaignCombat.damage(l,u,loss*RemoteRules.readiness(victim.getDouble("pressure")),victim.getUUID("owner"));
            if(u.ammo>0 && l.getGameTime()%100==7){
                u.ammo--;hits.merge(victim,heli?26d:32d,Double::sum);campaign.setDirty();
            }
        }
    }
    public boolean tick(ServerLevel l,boolean enabled){
        if(l.players().isEmpty())return false;
        var campaign=CampaignSavedData.get(l);
        if(campaign.paused)return false;
        if(!enabled || !campaign.enabled){
            // Disabling coordination must not strand a previously parked group.
            boolean changed=false;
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
        if(rows.isEmpty())return false;
        Map<CompoundTag,Double> hits=new IdentityHashMap<>();
        for(var r:rows)r.remove("seenBy75");
        for(var r:rows){
            if(!r.hasUUID("owner") && !CampaignCitySiege.running(l,CampaignSavedData.get(l),r.getInt("town"))){
                r.remove("people");continue;
            }
            if(near(l,pos(r),104))wake(l,r);
            else step(l,r,hits);
        }
        vehicles(l,hits);
        for(var r:rows){
            double damage=hits.getOrDefault(r,0d);
            r.putDouble("pressure",Math.min(100,Math.max(0,r.getDouble("pressure")-10)+damage*1.7));
            if(damage>0)hurt(l,r,damage);
        }
        rows.removeIf(r->r.getList("people",10).isEmpty());return true;
    }
}
