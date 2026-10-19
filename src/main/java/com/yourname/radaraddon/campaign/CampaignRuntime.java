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
    /** 节点所在控制区（CampaignNode.zone，随机分配、重建时可变）；单一势力后不能再用 faction 当战区下标。 */
    public static CampaignRegion region(CampaignSavedData d,CampaignNode n){int i=n.zone;return i>=0&&i<d.regions.size()?d.regions.get(i):null;}
    /** 单位所属节点的控制区；节点行缺失时按旧规则 id/3。 */
    public static int zoneOf(CampaignSavedData d,int node){CampaignNode n=d.nodes.get(node);return n!=null?n.zone:node<0?-1:node/3;}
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
        if(d.clock%200==0)rebalance(l,d);
        for(CampaignNode n:d.nodes.values()){
            CampaignBases.tick(l,d,n);
            updateNode(l,d,n);
        }
        CampaignBodies.schedule(l,d);
        CampaignIntel.tick(l,d);
        CampaignRaids.tick(l,d);
        CampaignRewards.deliver(l,d);
        d.prune();
        // Moving units, live battles and node state changes persist; an idle campaign only persists its clock once a minute.
        if(moved||d.clock%1200==0||d.nodes.values().stream().anyMatch(n->n.battleStart>=0||n.inTransit!=null||n.placing))d.setDirty();
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof ServerLevel l){CampaignIntel.clear(l);CampaignCombat.clear(l);CampaignEmcon.clear();}}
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
        // Seeds one apart gave java.util.Random nearly the same first draws, so zone and type came out correlated (whole zones of one type, 10-19): mix first.
        Random r=new Random(mix(l.getSeed()^id*0x9E3779B97F4A7C15L^d.clock*0xC2B2AE3D27D4EB4FL));
        // 每个控制区节点数不固定（用户 10-19）：随机控制区（单区上限 MAX_PER_ZONE）、随机选址；类型先补齐每区一个 PAC、一个岸舰，其余随机。
        int f=pickZone(d,r,-1);if(f<0)return;String need=needed(d,f,-1),type=need!=null?need:d.config.nodeType(r);Vec3 site=pickSite(l,d,f,r,-1,type.equals("COASTAL"));
        if(site==null&&type.equals("COASTAL")){coastMissed(f);type="PAC";site=pickSite(l,d,f,r,-1,false);} // 本区没有海岸：退回防空阵地
        if(site==null)return;
        CampaignNode n=new CampaignNode();n.id=id;n.faction=0;n.zone=f;n.type=type;n.pos=site;n.reserve=(int)d.config.get("reserve");n.nextPatrol=d.clock+d.config.ticks("patrol_min")+r.nextLong(Math.max(1,d.config.ticks("patrol_max")-d.config.ticks("patrol_min")+1));d.nodes.put(id,n);createComponents(l,d,n);
    }
    static final int MAX_PER_ZONE=5;
    /** 随机挑一个未满的控制区；self 为正在重建的节点（不计入自身）。 */
    private static int pickZone(CampaignSavedData d,Random r,int self){
        List<Integer> open=new ArrayList<>();for(int f=0;f<d.regions.size();f++){int z=f;if(d.nodes.values().stream().filter(n->n.id!=self&&n.zone==z).count()<MAX_PER_ZONE)open.add(f);}
        // Zones still missing their PAC / coastal battery come first.
        List<Integer> missing=open.stream().filter(z->needed(d,z,self)!=null).toList();
        List<Integer> pool=missing.isEmpty()?open:missing;
        return pool.isEmpty()?-1:pool.get(r.nextInt(pool.size()));
    }
    /** 每个控制区至少一个 PAC 防空、一个岸舰阵地（用户 10-19）；返回本区还缺的类型，齐了返回 null。本区连续选不到海岸址 COAST_GIVE_UP 次就当内陆区，不再要求岸舰。 */
    static String needed(CampaignSavedData d,int zone,int self){
        boolean pac=false,coastal=false;
        for(CampaignNode n:d.nodes.values())if(n.id!=self&&n.zone==zone&&!n.disabled){pac|=n.type.equals("PAC");coastal|=n.coastal();}
        return !pac?"PAC":!coastal&&(zone<0||zone>=COAST_MISSES.length||COAST_MISSES[zone]<COAST_GIVE_UP)?"COASTAL":null;
    }
    static final int COAST_GIVE_UP=3;
    /** 本进程内各区选海岸址失败次数（不存档：重启后再试几次）。 */
    private static final int[] COAST_MISSES=new int[4];
    private static void coastMissed(int zone){if(zone>=0&&zone<COAST_MISSES.length)COAST_MISSES[zone]++;}
    /** SplitMix64 finalizer: decorrelates nearby seeds before java.util.Random. */
    static long mix(long z){z=(z^(z>>>30))*0xBF58476D1CE4E5B9L;z=(z^(z>>>27))*0x94D049BB133111EBL;return z^(z>>>31);}
    /**
     * 旧档迁移（10-19）：已有 12 个节点不会再新建，扎堆的类型由这里补齐。只动本区类型有富余、还没布置方块、没开战的节点：
     * 退役旧部件、就地（岸舰不在海边则在本区另选海岸址）换成缺的类型。
     */
    private static void rebalance(ServerLevel l,CampaignSavedData d){
        for(int f=0;f<d.regions.size();f++){
            String need=needed(d,f,-1);if(need==null)continue;int zone=f;
            // Prefer a surplus node of this zone (converted in place); else move a spare one from a zone that keeps its own PAC/coastal and at least 2 nodes.
            CampaignNode donor=d.nodes.values().stream().filter(n->n.zone==zone&&idle(n)&&!n.type.equals(need)&&surplus(d,n)).min(Comparator.comparingInt(n->n.id)).orElse(null);
            if(donor==null)donor=d.nodes.values().stream().filter(n->n.zone!=zone&&idle(n)&&!n.strike()&&needed(d,n.zone,n.id)==null&&d.nodes.values().stream().filter(o->o.zone==n.zone&&!o.disabled).count()>2)
                .min(Comparator.comparingInt(n->n.id)).orElse(null);
            if(donor==null)continue;
            Vec3 site=donor.pos;
            if(donor.zone!=zone||need.equals("COASTAL")&&!CampaignTerrain.nearSea(l,donor.pos.x,donor.pos.z)){
                site=pickSite(l,d,zone,new Random(mix(l.getSeed()^d.clock^donor.id)),donor.id,need.equals("COASTAL"));
                if(site==null){if(need.equals("COASTAL"))coastMissed(zone);continue;}
            }
            donor.zone=zone;convert(l,d,donor,need,site);
        }
    }
    /** 可以改造的节点：没布置方块、没在布置、没开战、没被毁。 */
    static boolean idle(CampaignNode n){return !n.disabled&&!n.placed&&!n.placing&&n.battleStart<0&&n.blocks.isEmpty();}
    /** 换掉它本区仍有同类：雷达站随便换；PAC/岸舰要本区还有另一个同类。打击节点不动（绑着空袭战区）。 */
    static boolean surplus(CampaignSavedData d,CampaignNode n){
        if(n.type.equals("RADAR"))return true;if(!n.type.equals("PAC")&&!n.coastal())return false;
        return d.nodes.values().stream().anyMatch(o->o.id!=n.id&&o.zone==n.zone&&!o.disabled&&o.type.equals(n.type));
    }
    private static void convert(ServerLevel l,CampaignSavedData d,CampaignNode n,String type,Vec3 site){
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&!u.retired){u.retired=true;if(u.kind==CampaignKind.RADAR)com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(l,net.minecraft.core.BlockPos.containing(u.pos));}
        n.type=type;n.pos=site;n.diagnostic="";n.lockShip=0;n.lockSince=-1;n.fireWhy="";createComponents(l,d,n);d.setDirty();
        RadarAddonMod.LOGGER.info("Campaign node {} in zone {} converted to {} (zone composition)",n.id,n.zone,type);
    }
    /** 控制区内的陆地点：避开保护区/禁区/玩家 2500 格/其他节点 2200 格；找不到返回 null。 */
    private static Vec3 pickSite(ServerLevel l,CampaignSavedData d,int f,Random r,int self,boolean coast){
        double cx=(f%2==0?-1:1)*10000,cz=(f<2?-1:1)*10000;
        for(int attempt=0;attempt<8;attempt++){
            double a=r.nextDouble()*Math.PI*2,rad=1800+r.nextDouble()*2200,x=cx+Math.cos(a)*rad,z=cz+Math.sin(a)*rad;
            if(CampaignTerrain.protectedArea(l,x,z)||!d.regions.get(f).contains(x,z)||StrikeZoneOps.blocked(l,x,z)||!StrikeZoneOps.isLand(l,x,z))continue;
            if(l.players().stream().anyMatch(p->p.position().distanceToSqr(new Vec3(x,p.getY(),z))<2500d*2500))continue;
            if(d.nodes.values().stream().anyMatch(n->n.id!=self&&Math.hypot(n.pos.x-x,n.pos.z-z)<2200))continue;
            if(coast&&!CampaignTerrain.nearSea(l,x,z))continue;
            int y=l.getChunkSource().getGenerator().getBaseHeight((int)x,(int)z,Heightmap.Types.WORLD_SURFACE_WG,l,l.getChunkSource().randomState());
            return new Vec3(Math.floor(x),y,Math.floor(z));
        }
        return null;
    }
    static void createComponents(ServerLevel l,CampaignSavedData d,CampaignNode n){
        // 打击节点没有实体组件：就是绑定该节点的空袭战区（StrikeZoneOps），炸毁走战区结算。
        if(n.strike()){StrikeZoneOps.beginCampaignZone(l,n.id,n.pos.x,n.pos.z);return;}
        boolean pac=n.type.equals("PAC"),coastal=n.coastal();
        CampaignKind[] kinds=pac?new CampaignKind[]{CampaignKind.RADAR,CampaignKind.PAC2,CampaignKind.PAC3,CampaignKind.COMMAND,CampaignKind.SUPPLY}
            :coastal?new CampaignKind[]{CampaignKind.RADAR,CampaignKind.ASM,CampaignKind.ASM,CampaignKind.COMMAND,CampaignKind.SUPPLY}
            :new CampaignKind[]{CampaignKind.RADAR,CampaignKind.COMMAND,CampaignKind.SUPPLY};
        Vec3[] offsets=pac||coastal?new Vec3[]{new Vec3(0,0,0),new Vec3(-14,0,16),new Vec3(14,0,16),new Vec3(-12,0,-12),new Vec3(12,0,-12)}:new Vec3[]{new Vec3(0,0,0),new Vec3(-12,0,-12),new Vec3(12,0,-12)};
        for(int i=0;i<kinds.length;i++){Vec3 p=n.pos.add(offsets[i]);int y=l.getChunkSource().getGenerator().getBaseHeight((int)p.x,(int)p.z,Heightmap.Types.WORLD_SURFACE_WG,l,l.getChunkSource().randomState());newUnit(d,n,kinds[i],new Vec3(p.x,y,p.z));}
    }
    static CampaignUnit newUnit(CampaignSavedData d,CampaignNode n,CampaignKind kind,Vec3 p){
        long id=d.allocate();CampaignUnit u=new CampaignUnit(UUID.randomUUID(),id,n.id,n.faction,kind,p);u.born=d.clock;u.skill=.35+(id%4)*.15;
        u.blueprint=kind==CampaignKind.BOMBER?"default:il-28bomb":kind==CampaignKind.SHIP?"default:xgetl":(id%2==0?"default:noxes-FOX3":"default:noxes-FOX2");d.add(u);return u;
    }
    private static void updateNode(ServerLevel l,CampaignSavedData d,CampaignNode n){
        if(n.disabled){if(n.battleStart>=0&&d.clock-n.lastCombat>d.config.ticks("lost_contact"))CampaignReinforcements.end(n,d.clock,d.config);if(d.clock>=n.recoverAt&&near(l,n.pos)>4000&&n.battleStart<0&&n.blocks.isEmpty())rebuild(l,d,n);return;}
        boolean any=n.strike()?StrikeZoneOps.campaignZoneAlive(l,n.id):d.units.values().stream().anyMatch(u->u.node==n.id&&!u.kind.mobile()&&u.alive());
        if(!any){n.disabled=true;n.recoverAt=d.clock+d.config.ticks("recovery");d.setDirty();return;}
        boolean supply=componentAlive(d,n,CampaignKind.SUPPLY);
        if(n.nextRestock<=0){n.nextRestock=d.clock+restockPeriod(l,d,n);d.setDirty();}
        if(supply&&n.battleStart<0&&d.clock>=n.nextRestock){d.setDirty();n.nextRestock=d.clock+restockPeriod(l,d,n);n.reserve=Math.min((int)d.config.get("reserve"),n.reserve+1);for(CampaignKind k:new CampaignKind[]{CampaignKind.PAC2,CampaignKind.PAC3}){CampaignUnit launcher=component(d,n,k);if(launcher!=null&&launcher.alive())launcher.ammo=Math.min(k==CampaignKind.PAC3?12:4,launcher.ammo+(k==CampaignKind.PAC3?4:2));} // each resupply: PAC-3 +4, PAC-2 +2
            for(CampaignUnit launcher:d.units.values())if(launcher.node==n.id&&launcher.kind==CampaignKind.ASM&&launcher.alive())launcher.ammo=Math.min(CampaignUnit.ASM_ROUNDS,launcher.ammo+1);}
        // In battle the supply truck still reloads slowly (user 10-19): PAC-3 +1 every battle_reload seconds, PAC-2 +1 every other time.
        long reload=20*Math.max(1,Math.round(d.config.get("battle_reload")));
        if(supply&&n.battleStart>=0&&d.clock>n.battleStart&&d.clock%reload==0){boolean both=(d.clock/reload)%2==0;for(CampaignKind k:new CampaignKind[]{CampaignKind.PAC2,CampaignKind.PAC3}){if(k==CampaignKind.PAC2&&!both)continue;CampaignUnit launcher=component(d,n,k);if(launcher!=null&&launcher.alive()&&launcher.ammo<(k==CampaignKind.PAC3?12:4)){launcher.ammo++;d.setDirty();}}}
        if(supply&&componentAlive(d,n,CampaignKind.COMMAND)&&d.clock>=n.nextPatrol){d.setDirty();
            long groups=d.units.values().stream().filter(u->u.node==n.id&&u.kind==CampaignKind.FIGHTER&&u.alive()&&!u.reinforcement).map(u->u.group).distinct().count();
            Random r=new Random(l.getSeed()^d.clock^n.id);int count=d.config.patrolSize(r);
            int route=CampaignPatrol.pickRoute(d,n,CampaignKind.FIGHTER,r);
            if(groups<d.config.get("patrol_groups")&&n.reserve>0){int group=(int)d.nextId;for(int i=0;i<Math.min(count,n.reserve);i++){CampaignUnit u=newUnit(d,n,CampaignKind.FIGHTER,n.pos.add(i*45,Math.max(220,n.pos.y+140)-n.pos.y,0));u.group=group;u.vel=new Vec3(0,0,u.kind.speed);u.route=route;}n.reserve-=Math.min(count,n.reserve);}
            long min=d.config.ticks("patrol_min"),max=d.config.ticks("patrol_max");n.nextPatrol=d.clock+min+r.nextLong(Math.max(1,max-min+1));
            if(n.reserve>0&&r.nextInt(3)==0&&d.units.values().stream().noneMatch(u->zoneOf(d,u.node)==n.zone&&u.alive()&&(u.kind==CampaignKind.SHIP||u.kind==CampaignKind.BOMBER))){
                // 轰炸机也走巡逻航线：发现玩家船就攻击，发现飞机就返航并呼叫战斗机（engage）。
                if(r.nextBoolean()){CampaignUnit b=newUnit(d,n,CampaignKind.BOMBER,n.pos.add(0,200,0));b.group=(int)d.nextId;b.route=CampaignPatrol.pickRoute(d,n,CampaignKind.BOMBER,r);n.reserve--;}else if(CampaignTerrain.spawnShip(l,d,n))n.reserve--;
            }
        }
        if(n.battleStart>=0&&d.clock-n.lastCombat>d.config.ticks("lost_contact")){
            if(n.inTransit!=null){CampaignUnit u=d.units.get(n.inTransit);if(u!=null)u.task="RETURN";CampaignReinforcements.arrived(n,d.clock,d.config);}CampaignReinforcements.end(n,d.clock,d.config);
        }
        if(n.inTransit!=null){CampaignUnit u=d.units.get(n.inTransit);if(u==null||!u.alive()||!u.task.equals("REINFORCE"))CampaignReinforcements.arrived(n,d.clock,d.config);}
        // 打击节点没有指挥所：增援由战役统一从最近的有补给+指挥的节点调拦截机。
        if(!CampaignReinforcements.ready(n,d.clock,d.config)||!(n.strike()||componentAlive(d,n,CampaignKind.COMMAND)))return;
        UUID hostile;Vec3 lastKnown;long lastSeen;
        if(n.strike()){if(n.strikeHostile==null||n.strikeSeen<0)return;hostile=n.strikeHostile;lastKnown=n.strikePos;lastSeen=n.strikeSeen;}
        else{CampaignUnit focus=d.units.values().stream().filter(u->u.node==n.id&&u.alive()&&u.hostile!=null).findFirst().orElse(null);if(focus==null)return;hostile=focus.hostile;lastKnown=focus.lastKnown;lastSeen=focus.lastSeen;}
        // 增援看玩家载具（用户 10-19）：飞机 → 战斗机双机；船/地面 → 轰炸机 + 1 架护航。先就近抽调同区空闲巡逻组，再动预备队。
        ServerPlayer enemy=l.getServer().getPlayerList().getPlayer(hostile);
        CampaignKind lead=enemy==null||enemy.serverLevel()!=l||CampaignIntel.airborne(l,enemy)?CampaignKind.FIGHTER:CampaignKind.BOMBER;
        CampaignUnit patrol=d.units.values().stream().filter(u->u.alive()&&u.kind==lead&&!u.reinforcement&&u.hostile==null&&u.task.equals("PATROL")&&u.fuel>900&&zoneOf(d,u.node)==n.zone&&u.pos.distanceToSqr(lastKnown)<RETASK_RANGE*RETASK_RANGE)
            .min(Comparator.comparingDouble(u->u.pos.distanceToSqr(lastKnown))).orElse(null);
        if(patrol!=null){
            for(CampaignUnit u:d.units.values())if(u.alive()&&u.node==patrol.node&&u.group==patrol.group&&u.kind.mobile()&&u.hostile==null&&u.task.equals("PATROL"))reinforce(u,n,hostile,lastKnown,lastSeen);
            n.inTransit=patrol.id;n.dispatched++;d.setDirty();return;
        }
        CampaignNode source=d.nodes.values().stream().filter(s->s.faction==n.faction&&!s.disabled&&s.reserve>0&&componentAlive(d,s,CampaignKind.SUPPLY)&&componentAlive(d,s,CampaignKind.COMMAND))
            .min(Comparator.comparingDouble(s->s.pos.distanceToSqr(n.pos))).orElse(null);
        if(source==null)return;
        CampaignUnit u=newUnit(d,source,lead,source.pos.add(0,lead==CampaignKind.BOMBER?200:220,0));reinforce(u,n,hostile,lastKnown,lastSeen);source.reserve--;
        if(source.reserve>0){CampaignUnit wing=newUnit(d,source,CampaignKind.FIGHTER,source.pos.add(45,226,0));reinforce(wing,n,hostile,lastKnown,lastSeen);source.reserve--;}
        n.inTransit=u.id;n.dispatched++;d.setDirty();
    }
    static final double RETASK_RANGE=8000;
    private static void reinforce(CampaignUnit u,CampaignNode n,UUID hostile,Vec3 lastKnown,long lastSeen){
        u.group=-(n.id+1);u.battleNode=n.id;u.reinforcement=true;u.task="REINFORCE";u.hostile=hostile;u.lastKnown=lastKnown;u.lastSeen=lastSeen;
        if(u.vel.lengthSqr()<1e-6){Vec3 dir=lastKnown.subtract(u.pos);u.vel=new Vec3(dir.x,0,dir.z).normalize().scale(u.kind.speed);}
    }
    /** 被毁节点重建：换位置、可换控制区、随机类型（用户 10-19）；选不到址则一分钟后再试。 */
    private static void rebuild(ServerLevel l,CampaignSavedData d,CampaignNode n){
        Random r=new Random(mix(l.getSeed()^d.clock^((long)n.id<<40)));
        int f=pickZone(d,r,n.id);String need=f<0?null:needed(d,f,n.id),type=need!=null?need:d.config.nodeType(r);Vec3 site=f<0?null:pickSite(l,d,f,r,n.id,type.equals("COASTAL"));
        if(site==null&&f>=0&&type.equals("COASTAL")){coastMissed(f);type="PAC";site=pickSite(l,d,f,r,n.id,false);}
        if(site==null){n.recoverAt=d.clock+1200;d.setDirty();return;}
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile())u.retired=true;
        StrikeZoneOps.endCampaignZone(l,n.id);
        n.zone=f;n.pos=site;n.type=type;n.strikeHostile=null;n.strikeSeen=-1;
        n.disabled=false;d.setDirty();n.reserve=(int)d.config.get("reserve");n.placed=false;n.nextRestock=0;createComponents(l,d,n);n.nextPatrol=d.clock+d.config.ticks("patrol_min");
    }
    /** 补员周期：12000 tick，同控制区每个存活打击节点按 strike_restock 加速，下限 3000。 */
    static long restockPeriod(ServerLevel l,CampaignSavedData d,CampaignNode n){
        long strikes=d.nodes.values().stream().filter(s->s.strike()&&!s.disabled&&s.zone==n.zone&&StrikeZoneOps.campaignZoneAlive(l,s.id)).count();
        return restockPeriod(strikes,d.config.get("strike_restock"));
    }
    public static long restockPeriod(long strikes,double bonus){return Math.max(3000,Math.round(12000/(1+bonus*strikes)));}
    public static void engage(ServerLevel l,CampaignSavedData d,CampaignUnit u,ServerPlayer p,boolean observed){
        if(u.kind==CampaignKind.BOMBER&&u.task.equals("RAID"))return; // 空袭轰炸机不改航向，护航战斗机照常迎战
        boolean newlyHostile=u.hostile==null;u.hostile=p.getUUID();if(!observed&&newlyHostile){u.lastKnown=u.pos;u.lastSeen=d.clock;u.task="INVESTIGATE";}if(observed){u.lastKnown=CampaignIntel.playerPos(p);u.lastSeen=d.clock;}
        // 轰炸机（用户 10-19）：发现玩家的船优先攻击；发现飞机就返航，交给战斗机（下面照常开战触发增援）。
        if(observed&&u.kind==CampaignKind.BOMBER&&CampaignIntel.airborne(l,p))u.task="RETURN";
        // A reinforcement that sees the player itself engages; waiting to reach a moving aircraft's last position never happened.
        else if(observed&&!(u.kind.mobile()&&(u.fuel<=60||u.ammo<=0||u.task.equals("RETURN"))))u.task="ENGAGE";
        CampaignNode n=d.nodes.get(u.battleNode);if(n!=null)CampaignReinforcements.engage(n,d.clock,l.getSeed(),d.config);
    }
    private static void move(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        CampaignNode n=d.nodes.get(u.node);if(n==null)return;
        if(u.hostile!=null&&!u.task.equals("RAID")&&d.clock-u.lastSeen>d.config.ticks("lost_contact")){u.hostile=null;u.task="RETURN";}
        if(u.fuel<=60)u.task="RETURN";
        if(d.clock%20==Math.floorMod(u.contact,20))for(ServerPlayer player:l.players()){if(CampaignIntel.exempt(d,player))continue;Vec3 pp=CampaignIntel.playerPos(player);if(u.pos.distanceToSqr(pp)<64*64&&CampaignIntel.armed(l,player)){engage(l,d,u,player,true);break;}if((u.hostile!=null||(zoneOf(d,u.node)>=0&&zoneOf(d,u.node)<d.regions.size()&&d.regions.get(zoneOf(d,u.node)).contains(pp.x,pp.z)))&&CampaignIntel.enemySees(l,u,player,5000)){engage(l,d,u,player,true);break;}}
        Vec3 target;
        Vec3 waypoint=null;
        if(u.task.equals("RETURN"))target=u.home;
        else if(u.task.equals("RAID"))target=u.lastKnown.add(0,u.kind==CampaignKind.BOMBER?160:220,0);
        else if(u.hostile!=null)target=u.lastKnown.add(0,u.kind==CampaignKind.SHIP?0:45,0);
        else if((waypoint=CampaignPatrol.point(d,u))!=null)target=waypoint;
        else{double phase=d.clock/2400d+u.group*.9;target=u.home.add(Math.cos(phase)*(u.kind==CampaignKind.SHIP?200:1400),0,Math.sin(phase)*(u.kind==CampaignKind.SHIP?200:1400));}
        if(u.kind==CampaignKind.SHIP)target=new Vec3(target.x,u.pos.y,target.z);
        if(u.lastThreat+80>d.clock){double a=(u.id.getLeastSignificantBits()&1)==0?1:-1;Vec3 lateral=new Vec3(-u.vel.z,0,u.vel.x).normalize().scale(a*600);target=u.pos.add(lateral).add(0,u.kind==CampaignKind.SHIP?0:100*u.skill,0);}
        Vec3 desired=target.subtract(u.pos).normalize().scale(u.kind.speed),change=desired.subtract(u.vel);double limit=(u.kind==CampaignKind.SHIP?2:8+u.skill*10)/20;
        if(change.length()>limit)change=change.normalize().scale(limit);Vec3 velocity=u.vel.add(change),next=u.pos.add(velocity.scale(.05));
        if(CampaignTerrain.clearStep(l,u,next)){u.pos=next;u.vel=velocity;if(velocity.lengthSqr()>.01)u.rotation.slerp(new org.joml.Quaterniond().rotationYXZ(Math.atan2(-velocity.x,velocity.z),Math.atan2(velocity.y,Math.hypot(velocity.x,velocity.z)),0),.05);u.fuel=Math.max(0,u.fuel-.05);}else{u.diagnostic="terrain_wait";u.vel=u.vel.scale(.98);}
        if(u.task.equals("REINFORCE")&&u.pos.distanceTo(target)<250){u.task="ENGAGE";}
        if(waypoint!=null&&CampaignPatrol.arrived(u.pos,waypoint)){u.leg++;d.setDirty();}
        CampaignRaids.overTarget(l,d,u);
        if(u.task.equals("RETURN")&&u.pos.distanceTo(target)<180){u.retired=true;if(!n.disabled&&componentAlive(d,n,CampaignKind.SUPPLY))n.reserve=Math.min((int)d.config.get("reserve"),n.reserve+1);}
    }
    public static double near(ServerLevel l,Vec3 p){double best=Double.POSITIVE_INFINITY;for(ServerPlayer player:l.players())if(!player.isSpectator())best=Math.min(best,CampaignIntel.playerPos(player).distanceTo(p));return best;}
}
