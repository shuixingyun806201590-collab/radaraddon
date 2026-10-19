package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.strike.StrikeZoneOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class CampaignRuntime {
    private CampaignRuntime(){}
    public static boolean enabled(ServerLevel l){return VsPhysics.isLiveLevel(l)&&l.dimension()==Level.OVERWORLD&&CampaignSavedData.get(l).enabled;}
    /** Hot path (TAOV targeting mixins, entity join, flying weapons, sensors): O(1) by contact id or indexed ship id. */
    public static CampaignUnit unit(ServerLevel l,long id){if(id<=0||!VsPhysics.isLiveLevel(l)||l.dimension()!=Level.OVERWORLD)return null;CampaignSavedData d=CampaignSavedData.get(l);CampaignUnit u=d.contacts.get(id);return u!=null?u:d.byShip(id);}
    public static CampaignUnit component(CampaignSavedData d,CampaignNode n,CampaignKind k){if(n==null)return null;for(CampaignUnit u:d.units.values())if(u.node==n.id&&u.kind==k&&!u.retired)return u;return null;}
    /** 节点所在地理战区（节点 id/3）；单一势力后不能再用 faction 当战区下标。 */
    public static CampaignRegion region(CampaignSavedData d,CampaignNode n){int i=n.id/3;return i>=0&&i<d.regions.size()?d.regions.get(i):null;}
    public static boolean componentAlive(CampaignSavedData d,CampaignNode n,CampaignKind k){CampaignUnit u=component(d,n,k);return u!=null&&u.alive();}
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.level instanceof ServerLevel l)||!VsPhysics.isLiveLevel(l)||l.dimension()!=Level.OVERWORLD)return;
        CampaignSavedData d=CampaignSavedData.get(l);if(!d.enabled)return;boolean held=d.paused||l.players().stream().noneMatch(p->!p.isSpectator()&&!(p instanceof net.minecraftforge.common.util.FakePlayer));CampaignBodies.holdAll(l,d,held);if(held){for(CampaignUnit unit:d.units.values())if(unit.kind==CampaignKind.RADAR)com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(l,net.minecraft.core.BlockPos.containing(unit.pos));return;}
        d.clock++;
        com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.setEnabled(true);
        com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.prepare(l);
        com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.drain(l);
        if(!d.initialized)initialize(l,d);
        CampaignCombat.tick(l,d);CampaignThreats.tick(l,d);boolean moved=false;
        for(CampaignUnit u:new ArrayList<>(d.units.values())){
            if(!u.alive()||!u.kind.mobile())continue;
            if(u.live()){CampaignBodies.update(l,d,u);moved=true;continue;}
            if(!u.representation.equals("VIRTUAL"))continue; // an interrupted transfer must reconcile before movement
            move(l,d,u);moved=true;
        }
        if(d.clock%20!=0)return;
        if(d.nodes.size()<12)createNode(l,d);
        for(CampaignNode n:d.nodes.values()){
            CampaignBases.tick(l,d,n);
            updateNode(l,d,n);
        }
        CampaignBodies.schedule(l,d);
        CampaignIntel.tick(l,d);
        CampaignRewards.deliver(l,d);
        d.prune();
        // Moving units, live battles and node state changes persist; an idle campaign only persists its clock once a minute.
        if(moved||d.clock%1200==0||d.nodes.values().stream().anyMatch(n->n.battleStart>=0||n.inTransit!=null||n.placing))d.setDirty();
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof ServerLevel l){CampaignIntel.clear(l);CampaignCombat.clear(l);}}
    private static void initialize(ServerLevel l,CampaignSavedData d){
        // 单一敌对势力（用户 10-19）：四个地理战区同色，共 12 节点，每区 3 个。
        int[] colors={0xDE7164,0xDE7164,0xDE7164,0xDE7164};Random r=new Random(l.getSeed()^0x43414d504149474eL);
        for(int f=0;f<4;f++){CampaignRegion region=new CampaignRegion();region.id=f;region.color=colors[f];double cx=(f%2==0?-1:1)*10000,cz=(f<2?-1:1)*10000;
            for(int i=0;i<12;i++){double a=i*Math.PI/6,rad=6200+r.nextDouble()*1600;region.x[i]=cx+Math.cos(a)*rad;region.z[i]=cz+Math.sin(a)*rad;}var spawn=l.getSharedSpawnPos();region.exclusions.add(new Vec3(spawn.getX(),3000,spawn.getZ()));
            for(var player:l.getServer().getPlayerList().getPlayers()){var bed=player.getRespawnPosition();if(bed!=null&&player.getRespawnDimension()==l.dimension()&&region.exclusions.size()<128)region.exclusions.add(new Vec3(bed.getX(),2000,bed.getZ()));}
            for(var tag:com.yourname.radaraddon.harbor.AiDenyZoneStorage.get(l).save(new net.minecraft.nbt.CompoundTag()).getList("Zones",10)){var row=(net.minecraft.nbt.CompoundTag)tag;var p=net.minecraft.core.BlockPos.of(row.getLong("P"));if(region.exclusions.size()<128)region.exclusions.add(new Vec3(p.getX(),row.getInt("R"),p.getZ()));}
            d.regions.add(region);}
        d.initialized=true;d.setDirty();
    }
    private static void createNode(ServerLevel l,CampaignSavedData d){
        // Never reuse the id of a set-aside node row: its surviving units still reference it.
        Set<Integer> used=new HashSet<>(d.nodes.keySet());for(CampaignUnit u:d.units.values())used.add(u.node);int id=0;while(id<12&&used.contains(id))id++;if(id>=12)return;
        int f=id/3;/* 地理战区，不是势力 */Random r=new Random(l.getSeed()+id*7919L+d.clock/20);
        for(int attempt=0;attempt<4;attempt++){
            double cx=(f%2==0?-1:1)*10000,cz=(f<2?-1:1)*10000,a=(id%3)*Math.PI*2/3+r.nextDouble()*.8;
            double x=cx+Math.cos(a)*(1800+r.nextDouble()*2200),z=cz+Math.sin(a)*(1800+r.nextDouble()*2200);
            if(CampaignTerrain.protectedArea(l,x,z)||!d.regions.get(f).contains(x,z)||StrikeZoneOps.blocked(l,x,z)||!StrikeZoneOps.isLand(l,x,z))continue;
            if(l.players().stream().anyMatch(p->p.position().distanceToSqr(new Vec3(x,p.getY(),z))<2500d*2500))continue;
            if(d.nodes.values().stream().anyMatch(n->Math.hypot(n.pos.x-x,n.pos.z-z)<2200))continue;
            int y=l.getChunkSource().getGenerator().getBaseHeight((int)x,(int)z,Heightmap.Types.WORLD_SURFACE_WG,l,l.getChunkSource().randomState());
            CampaignNode n=new CampaignNode();n.id=id;n.faction=0;n.pos=new Vec3(Math.floor(x),y,Math.floor(z));n.reserve=(int)d.config.get("reserve");n.nextPatrol=d.clock+d.config.ticks("patrol_min")+r.nextLong(Math.max(1,d.config.ticks("patrol_max")-d.config.ticks("patrol_min")+1));d.nodes.put(id,n);createComponents(l,d,n);break;
        }
    }
    static void createComponents(ServerLevel l,CampaignSavedData d,CampaignNode n){
        CampaignKind[] kinds={CampaignKind.RADAR,CampaignKind.PAC2,CampaignKind.PAC3,CampaignKind.COMMAND,CampaignKind.SUPPLY};
        Vec3[] offsets={new Vec3(0,0,0),new Vec3(-14,0,16),new Vec3(14,0,16),new Vec3(-12,0,-12),new Vec3(12,0,-12)};
        for(int i=0;i<kinds.length;i++){Vec3 p=n.pos.add(offsets[i]);int y=l.getChunkSource().getGenerator().getBaseHeight((int)p.x,(int)p.z,Heightmap.Types.WORLD_SURFACE_WG,l,l.getChunkSource().randomState());newUnit(d,n,kinds[i],new Vec3(p.x,y,p.z));}
    }
    static CampaignUnit newUnit(CampaignSavedData d,CampaignNode n,CampaignKind kind,Vec3 p){
        long id=d.allocate();CampaignUnit u=new CampaignUnit(UUID.randomUUID(),id,n.id,n.faction,kind,p);u.born=d.clock;u.skill=.35+(id%4)*.15;
        u.blueprint=kind==CampaignKind.BOMBER?"default:il-28bomb":kind==CampaignKind.SHIP?"default:xgetl":(id%2==0?"default:noxes-FOX3":"default:noxes-FOX2");d.add(u);return u;
    }
    private static void updateNode(ServerLevel l,CampaignSavedData d,CampaignNode n){
        if(n.disabled){if(n.battleStart>=0&&d.clock-n.lastCombat>d.config.ticks("lost_contact"))CampaignReinforcements.end(n,d.clock,d.config);if(d.clock>=n.recoverAt&&near(l,n.pos)>4000&&n.battleStart<0&&n.blocks.isEmpty()){
            for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile())u.retired=true;
            n.disabled=false;d.setDirty();n.reserve=(int)d.config.get("reserve");n.placed=false;createComponents(l,d,n);n.nextPatrol=d.clock+d.config.ticks("patrol_min");
        }return;}
        boolean any=d.units.values().stream().anyMatch(u->u.node==n.id&&!u.kind.mobile()&&u.alive());
        if(!any){n.disabled=true;n.recoverAt=d.clock+d.config.ticks("recovery");d.setDirty();return;}
        boolean supply=componentAlive(d,n,CampaignKind.SUPPLY);
        if(supply&&n.battleStart<0&&d.clock%12000==0){d.setDirty();n.reserve=Math.min((int)d.config.get("reserve"),n.reserve+1);for(CampaignKind k:new CampaignKind[]{CampaignKind.PAC2,CampaignKind.PAC3}){CampaignUnit launcher=component(d,n,k);if(launcher!=null&&launcher.alive())launcher.ammo=Math.min(k==CampaignKind.PAC3?12:4,launcher.ammo+1);}}
        if(supply&&componentAlive(d,n,CampaignKind.COMMAND)&&d.clock>=n.nextPatrol){d.setDirty();
            long groups=d.units.values().stream().filter(u->u.node==n.id&&u.kind==CampaignKind.FIGHTER&&u.alive()&&!u.reinforcement).map(u->u.group).distinct().count();
            Random r=new Random(l.getSeed()^d.clock^n.id);int count=d.config.patrolSize(r);
            if(groups<d.config.get("patrol_groups")&&n.reserve>0){int group=(int)d.nextId;for(int i=0;i<Math.min(count,n.reserve);i++){CampaignUnit u=newUnit(d,n,CampaignKind.FIGHTER,n.pos.add(i*45,Math.max(220,n.pos.y+140)-n.pos.y,0));u.group=group;u.vel=new Vec3(0,0,u.kind.speed);}n.reserve-=Math.min(count,n.reserve);}
            long min=d.config.ticks("patrol_min"),max=d.config.ticks("patrol_max");n.nextPatrol=d.clock+min+r.nextLong(Math.max(1,max-min+1));
            if(n.reserve>0&&r.nextInt(3)==0&&d.units.values().stream().noneMatch(u->u.node/3==n.id/3&&u.alive()&&(u.kind==CampaignKind.SHIP||u.kind==CampaignKind.BOMBER))){
                if(r.nextBoolean()){newUnit(d,n,CampaignKind.BOMBER,n.pos.add(0,200,0));n.reserve--;}else if(CampaignTerrain.spawnShip(l,d,n))n.reserve--;
            }
        }
        if(n.battleStart>=0&&d.clock-n.lastCombat>d.config.ticks("lost_contact")){
            if(n.inTransit!=null){CampaignUnit u=d.units.get(n.inTransit);if(u!=null)u.task="RETURN";CampaignReinforcements.arrived(n,d.clock,d.config);}CampaignReinforcements.end(n,d.clock,d.config);
        }
        if(n.inTransit!=null){CampaignUnit u=d.units.get(n.inTransit);if(u==null||!u.alive()||!u.task.equals("REINFORCE"))CampaignReinforcements.arrived(n,d.clock,d.config);}
        if(!CampaignReinforcements.ready(n,d.clock,d.config)||!componentAlive(d,n,CampaignKind.COMMAND))return;
        CampaignNode source=d.nodes.values().stream().filter(s->s.faction==n.faction&&!s.disabled&&s.reserve>0&&componentAlive(d,s,CampaignKind.SUPPLY)&&componentAlive(d,s,CampaignKind.COMMAND))
            .min(Comparator.comparingDouble(s->s.pos.distanceToSqr(n.pos))).orElse(null);
        if(source==null)return;
        CampaignUnit focus=d.units.values().stream().filter(u->u.node==n.id&&u.alive()&&u.hostile!=null).findFirst().orElse(null);
        if(focus==null)return;
        CampaignUnit u=newUnit(d,source,CampaignKind.FIGHTER,source.pos.add(0,220,0));u.group=-(n.id+1);u.battleNode=n.id;u.reinforcement=true;u.task="REINFORCE";u.hostile=focus.hostile;u.lastKnown=focus.lastKnown;u.lastSeen=focus.lastSeen;
        source.reserve--;n.inTransit=u.id;n.dispatched++;d.setDirty();
    }
    public static void engage(ServerLevel l,CampaignSavedData d,CampaignUnit u,ServerPlayer p,boolean observed){
        boolean newlyHostile=u.hostile==null;u.hostile=p.getUUID();if(!observed&&newlyHostile){u.lastKnown=u.pos;u.lastSeen=d.clock;u.task="INVESTIGATE";}if(observed){u.lastKnown=CampaignIntel.playerPos(p);u.lastSeen=d.clock;}
        if(observed&&!u.task.equals("REINFORCE")&&!(u.kind.mobile()&&(u.fuel<=60||u.ammo<=0||u.task.equals("RETURN"))))u.task="ENGAGE";
        CampaignNode n=d.nodes.get(u.battleNode);if(n!=null)CampaignReinforcements.engage(n,d.clock,l.getSeed(),d.config);
    }
    private static void move(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        CampaignNode n=d.nodes.get(u.node);if(n==null)return;
        if(u.hostile!=null&&d.clock-u.lastSeen>d.config.ticks("lost_contact")){u.hostile=null;u.task="RETURN";}
        if(u.fuel<=60)u.task="RETURN";
        if(d.clock%20==Math.floorMod(u.contact,20))for(ServerPlayer player:l.players()){if(player.isSpectator()||player.isCreative())continue;Vec3 pp=CampaignIntel.playerPos(player);if(u.pos.distanceToSqr(pp)<64*64&&CampaignIntel.armed(l,player)){engage(l,d,u,player,true);break;}if((u.hostile!=null||(u.node>=0&&u.node/3<d.regions.size()&&d.regions.get(u.node/3).contains(pp.x,pp.z)))&&CampaignIntel.enemySees(l,u,player,5000)){engage(l,d,u,player,true);break;}}
        Vec3 target;
        if(u.task.equals("RETURN"))target=u.home;
        else if(u.hostile!=null)target=u.lastKnown.add(0,u.kind==CampaignKind.SHIP?0:45,0);
        else{double phase=d.clock/2400d+u.group*.9;target=u.home.add(Math.cos(phase)*(u.kind==CampaignKind.SHIP?200:1400),0,Math.sin(phase)*(u.kind==CampaignKind.SHIP?200:1400));}
        if(u.kind==CampaignKind.SHIP)target=new Vec3(target.x,u.pos.y,target.z);
        if(u.lastThreat+80>d.clock){double a=(u.id.getLeastSignificantBits()&1)==0?1:-1;Vec3 lateral=new Vec3(-u.vel.z,0,u.vel.x).normalize().scale(a*600);target=u.pos.add(lateral).add(0,u.kind==CampaignKind.SHIP?0:100*u.skill,0);}
        Vec3 desired=target.subtract(u.pos).normalize().scale(u.kind.speed),change=desired.subtract(u.vel);double limit=(u.kind==CampaignKind.SHIP?2:8+u.skill*10)/20;
        if(change.length()>limit)change=change.normalize().scale(limit);Vec3 velocity=u.vel.add(change),next=u.pos.add(velocity.scale(.05));
        if(CampaignTerrain.clearStep(l,u,next)){u.pos=next;u.vel=velocity;if(velocity.lengthSqr()>.01)u.rotation.slerp(new org.joml.Quaterniond().rotationYXZ(Math.atan2(-velocity.x,velocity.z),Math.atan2(velocity.y,Math.hypot(velocity.x,velocity.z)),0),.05);u.fuel=Math.max(0,u.fuel-.05);}else{u.diagnostic="terrain_wait";u.vel=u.vel.scale(.98);}
        if(u.task.equals("REINFORCE")&&u.pos.distanceTo(target)<250){u.task="ENGAGE";}
        if(u.task.equals("RETURN")&&u.pos.distanceTo(target)<180){u.retired=true;if(!n.disabled&&componentAlive(d,n,CampaignKind.SUPPLY))n.reserve=Math.min((int)d.config.get("reserve"),n.reserve+1);}
    }
    public static double near(ServerLevel l,Vec3 p){double best=Double.POSITIVE_INFINITY;for(ServerPlayer player:l.players())if(!player.isSpectator())best=Math.min(best,CampaignIntel.playerPos(player).distanceTo(p));return best;}
}
