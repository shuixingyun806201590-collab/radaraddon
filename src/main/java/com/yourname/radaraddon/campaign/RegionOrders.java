package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.campaign.contest.ContestGroundPlan;
import com.yourname.radaraddon.campaign.siege.*;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

/** Per-overworld server scheduler. Player ground trips own a bounded sliding chunk window. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class RegionOrders extends SavedData {
    final Map<UUID,RegionTask> plans=new LinkedHashMap<>();
    private final Map<Integer,RegionTask> campaign=new HashMap<>();
    final Map<String,Participant> units=new LinkedHashMap<>();
    final Map<UUID,Long> requests=new HashMap<>(), edits=new HashMap<>();
    final Map<UUID,Long> probes=new HashMap<>();
    final RegionTransit transit=new RegionTransit();
    private final RegionFlights helicopters=new RegionFlights();
    final RegionAir air=new RegionAir();
    private final Map<UUID,List<Participant>> owners=new HashMap<>();
    private final Map<Integer,List<Participant>> towns=new HashMap<>();
    private final Map<String,RegionTask> focus=new HashMap<>();
    public static long focusShip(ServerLevel l,String key){
        if(l!=l.getServer().overworld())return 0;
        var t=get(l).focus.get(key);return t==null || t.attack==null?0:t.attackHull;
    }
    public static Integer focusId(ServerLevel l,String key){
        if(l!=l.getServer().overworld())return null;
        var t=get(l).focus.get(key);return t==null?null:t.attack;
    }
    private final Set<String> assault=new HashSet<>();
    static boolean armorMayPush(ServerLevel level,String key) {
        if(level!=level.getServer().overworld())return true;
        var r=get(level);
        return !r.goals.containsKey(key) || r.assault.contains(key);
    }
    private final Map<String,Vec3> goals=new HashMap<>();
    private final Map<String,Participant> assigned=new HashMap<>();
    private final Set<UUID> ready=new HashSet<>();
    private final Deque<RegionTask> pending=new ArrayDeque<>();
    private final Deque<String> trace=new ArrayDeque<>();
    private final long[] times=new long[240];
    private int samples,index,rotation;
    private long lastScan=-100,lastAuto=-100,lastSnapshot=-100;
    boolean enabled=true, urgent=true;

    final com.yourname.radaraddon.campaign.soldier.RemoteSquads outside=new com.yourname.radaraddon.campaign.soldier.RemoteSquads();
    public static com.yourname.radaraddon.campaign.soldier.RemoteSquads remoteGroups(ServerLevel l){return get(l).outside;}
    public static void witnessed(ServerPlayer viewer,java.util.function.BiConsumer<Integer,Vec3> sink){
        var l=viewer.serverLevel();
        if(l!=l.getServer().overworld())return;
        var service=get(l);
        if(!service.enabled)return;
        var plan=service.membership(viewer.getUUID());
        var campaign=CampaignSavedData.get(l);
        if(campaign.paused || !campaign.enabled)return;
        service.outside.witnessed(l.getGameTime(),owner->viewer.getUUID().equals(owner)
                || plan!=null && plan.joined.contains(owner) && plan.team.equals(team(viewer)),sink);
    }
    public static boolean defend(ServerLevel l,int town,Vec3 point,com.yourname.radaraddon.campaign.soldier.SquadTemplate type){
        var service=get(l);
        int before=service.outside.count(null,town);
        service.outside.wave(l,town,point,point,type);
        if(service.outside.count(null,town)==before)return false;
        service.setDirty();return true;
    }
    public static void remoteDirty(ServerLevel l){get(l).setDirty();}
    public static int deploy(ServerLevel l,int town,UUID owner,Vec3 from,Vec3 target,int count){
        var service=get(l);
        int n=service.outside.deploy(l,town,owner,from,target,count);
        if(n>0)service.setDirty();
        return n;
    }
    public static int remote(ServerLevel l,UUID owner,int town){return get(l).outside.count(owner,town);}
    public static boolean fieldContact(ServerLevel l,net.minecraft.world.phys.AABB box){
        if(box.minY>l.getMaxBuildHeight()+96||!CampaignProtection.active(l)||!l.getServer().isSameThread())return false;
        var area=box.inflate(96);
        return get(l).outside.nearby(area)||FrontReserve.of(l).near(area);
    }
    public static void splash(ServerLevel l,Vec3 point,double radius,UUID event,boolean primary){
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(l)||l.dimension()!=net.minecraft.world.level.Level.OVERWORLD || !l.getServer().isSameThread())return;
        var d=CampaignSavedData.get(l);
        if(!d.enabled || d.paused)return;
        var data=get(l);
        if(data.outside.blast(l,point,radius,event,primary))data.setDirty();
    }
    static RegionOrders get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(RegionOrders::load,RegionOrders::new,"radaraddon_coordination");
    }
    private static RegionOrders load(CompoundTag tag) {
        RegionOrders r=new RegionOrders();
        r.outside.load(tag);
        r.enabled=!tag.getBoolean("disabled");
        RegionPlanData.load(tag.getList("plans",Tag.TAG_COMPOUND),r.plans);
        return r;
    }
    @Override public CompoundTag save(CompoundTag tag) {
        outside.write(tag);
        tag.putBoolean("disabled",!enabled);
        tag.put("plans",RegionPlanData.save(plans));
        return tag;
    }
    public static Vec3 location(ServerLevel l,String key,double y) {
        if(l==null || l!=l.getServer().overworld())return null;
        Vec3 p=get(l).goals.get(key);
        return p==null?null:new Vec3(p.x,y,p.z);
    }
    static String team(ServerPlayer p) {
        String key=TaovFactionBridge.teamKey(p);
        return key==null || key.isBlank()?p.getUUID().toString():key;
    }
    RegionTask membership(UUID id) {
        for(RegionTask t:plans.values())if(t.joined.contains(id))return t;
        return null;
    }
    void changed(RegionTask t,String message) {
        t.version++; t.dirty=true; urgent=true; setDirty(); note(t,message);
    }
    private void note(RegionTask t,String message) {
        if(trace.size()>=24)trace.removeFirst();
        trace.addLast(lastScan+" "+t.id.toString().substring(0,6)+" "+message);
    }
    static RegionGoal point(int x,int z) {
        int slot=CampaignCitySiege.activeSlot();
        SiegeSectors sec=CampaignCitySiege.sectorsOf(slot);
        int i=sec==null?-1:sec.at(x,z);
        return i<0 ? new RegionGoal(x,z,-1,-1) : zone(slot,sec,i);
    }
    private static RegionGoal zone(int slot,SiegeSectors sectors,int i) {
        SiegeZone zone=sectors.zones.get(i);
        return new RegionGoal(zone.x,zone.z,slot,i);
    }
    private static RegionGoal next(RegionGoal old) {
        SiegeSectors sec=CampaignCitySiege.sectorsOf(old.town());
        if(sec==null || old.sector()<0 || old.sector()>=sec.zones.size())return null;
        RegionGoal result=null;
        double best=Double.MAX_VALUE;
        for(int i=0;i<sec.zones.size();i++) {
            if(i==old.sector() || CampaignCitySiege.holder(old.town(),i)==SiegeCapture.OURS)continue;
            RegionGoal candidate=zone(old.town(),sec,i);
            double cost=old.distance(candidate.x(),candidate.z())+(sec.touch[old.sector()][i]?0:10000);
            if(cost<best){best=cost;result=candidate;}
        }
        return result;
    }
    private void auto(CampaignSavedData d) {
        Set<Integer> keep=new HashSet<>();
        if(d.enabled && !d.paused) {
            int slot=CampaignCitySiege.activeSlot();
            SiegeSectors sec=CampaignCitySiege.sectorsOf(slot);
            if(sec!=null) {
                int i=CampaignCitySiege.regionalSector(slot);
                if(i>=0 && i<sec.zones.size())adopt(keep,zone(slot,sec,i));
            }
            for(CampaignSite site:d.sites)if(CampaignContestGround.fighting(site) && CampaignIntel.inWorld(site.pos))
                adopt(keep,new RegionGoal((int)Math.floor(site.pos.x),(int)Math.floor(site.pos.z),
                    ContestGroundPlan.soldierKey(site.id),-1));
        }
        campaign.keySet().retainAll(keep);
    }
    private void adopt(Set<Integer> keep,RegionGoal goal) {
        keep.add(goal.town());
        RegionTask t=campaign.computeIfAbsent(goal.town(),k->new RegionTask(UUID.randomUUID(),null,"",goal,RegionTask.ADVANCE));
        if(!t.goal.equals(goal))t.move(goal,RegionTask.ADVANCE);
    }

    @SubscribeEvent public static void stopping(net.minecraftforge.event.server.ServerStoppingEvent e){
        var l=e.getServer().overworld();
        if(l!=null && VS2ReflectionHelper.isLiveMinecraftLevel(l))get(l).outside.stopping(l);
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END)return;
        ServerLevel l=e.getServer().overworld();
        if(l==null || !VS2ReflectionHelper.isLiveMinecraftLevel(l))return;
        if(com.yourname.radaraddon.eventplatform.EventPlatform.continent(l))return;
        RegionOrders service=get(l);
        CampaignSiegeData.get(l).territory.signals.trail(l);
        if(l.getGameTime()%20==7){
            if(service.outside.tick(l,service.enabled))service.setDirty();
            var siege=CampaignSiegeData.get(l);
            siege.territory.tick(l,siege,service.outside);
        }
        if(service.enabled)service.run(l,l.getGameTime());
        else if(l.getGameTime()%5==0){service.helicopters.begin();service.helicopters.finish(l);}
    }

    private void refreshOwners(ServerLevel l) {
        ready.clear();
        Map<UUID,String> online=new HashMap<>();
        for(ServerPlayer p:l.players())if(!p.isSpectator() && p.isAlive())online.put(p.getUUID(),team(p));
        for(Iterator<RegionTask> it=plans.values().iterator();it.hasNext();) {
            RegionTask t=it.next();
            if(online.containsKey(t.leader) && !t.team.equals(online.get(t.leader))) {
                it.remove(); setDirty(); continue;
            }
            if(t.joined.removeIf(id->online.containsKey(id) && !t.team.equals(online.get(id))))changed(t,"队伍变化");
            if(!online.containsKey(t.leader))continue;
            for(UUID id:t.joined)if(online.containsKey(id))ready.add(id);
        }
    }
    private final Set<String> remoteFoot=new HashSet<>();
    private void register(Participant p) {
        if(!Double.isFinite(p.x()+p.z()))return;
        units.put(p.key(),p);
        if(p.owner()==null)towns.computeIfAbsent(p.town(),k->new ArrayList<>()).add(p);
        else owners.computeIfAbsent(p.owner(),k->new ArrayList<>()).add(p);
    }
    boolean snapshotDue(long now) { return now-lastSnapshot>=5; }

    void scan(ServerLevel l,CampaignSavedData d,long now) {
        lastScan=lastSnapshot=now;
        refreshOwners(l);
        units.clear(); owners.clear(); towns.clear();
        RegionSquads.collect(l,this::register);
        remoteFoot.clear();
        outside.collect(p->{
            if(units.containsKey(p.key()))return;
            remoteFoot.add(p.key());
            register(p);
        });
        FriendlyArmor.collectRegion(l,this::register);
        if(!campaign.isEmpty())CampaignGroundTanks.collectRegion(d,this::register);
        air.collect(l,d,!campaign.isEmpty(),this::register);
        air.apply(goals);
    }
    private List<Participant> pool(RegionTask t) {
        if(t.leader==null)return towns.getOrDefault(t.goal.town(),List.of());
        if(t.individual){
            Participant u=units.get(t.selected.iterator().next());
            return u!=null && u.owner()!=null && ready.contains(u.owner()) && t.permits(u) &&
                air.allowed(u.key(),t.team,t.iff)?List.of(u):List.of();
        }
        List<Participant> pool=new ArrayList<>();
        for(UUID owner:t.joined)if(ready.contains(owner)) {
            for(Participant u:owners.getOrDefault(owner,List.of())) {
                if(t.routes.containsKey(u.key()) || !air.allowed(u.key(),t.team,t.iff))continue;
                if(t.active.containsKey(u.key()) || t.selected.contains(u.key()) ||
                    t.goal.distance(u.x(),u.z())<=(u.air()?8192:32768))pool.add(u);
            }
        }
        return pool;
    }

    private List<RegionTask> roster() {
        List<RegionTask> work=new ArrayList<>();
        for(RegionTask parent:plans.values()){
            work.add(parent);
            for(RegionTask child:parent.routes.values()){
                child.syncFrom(parent);
                work.add(child);
            }
        }
        work.addAll(campaign.values());
        return work;
    }

    private void run(ServerLevel l,long now) {
        if(!urgent && pending.isEmpty() && now-lastScan<5)return;
        if(now%200<5) {
            transit.buildings.queries.entrySet().removeIf(e->now-e.getValue()>1200);
            probes.entrySet().removeIf(e->now-e.getValue()>1200);
            requests.entrySet().removeIf(e->now-e.getValue()>1200);
            edits.entrySet().removeIf(e->now-e.getValue()>1200);
        }
        long start=System.nanoTime();
        if(urgent || pending.isEmpty()) {
            CampaignSavedData d=CampaignSavedData.get(l);
            if(now-lastAuto>=20 || urgent){auto(d);lastAuto=now;}
            if(plans.isEmpty() && campaign.isEmpty() && goals.isEmpty()) {
                helicopters.begin();helicopters.finish(l);
                focus.clear();assault.clear();transit.clear(l);
                lastScan=now; lastSnapshot=-100; urgent=false; pending.clear(); air.clear(); units.clear(); owners.clear(); towns.clear();
                return;
            }
            scan(l,d,now);
            List<RegionTask> work=roster();
            if(!work.isEmpty())Collections.rotate(work,rotation++%work.size());
            work.sort(Comparator.<RegionTask>comparingInt(t->t.dirty?-1:0).thenComparingInt(t->-t.priority));
            pending.clear(); pending.addAll(work);
            urgent=false;
        }
        // All pools are disjoint by construction (one active membership per owner or campaign site).
        do {
            RegionTask t=pending.pollFirst();
            if(t==null)break;
            update(l,t,now);
        } while(System.nanoTime()-start<1_000_000);
        publish(l);
        times[index++]=System.nanoTime()-start;
        if(index==times.length)index=0;
        samples=Math.min(times.length,samples+1);
    }

    private void update(ServerLevel l,RegionTask t,long now) {
        String previous=t.phase;
        List<Participant> pool=pool(t);
        Map<String,Participant> local=new HashMap<>();
        int hash=0;
        for(Participant p:pool) {
            local.put(p.key(),p);
            if(p.available() && t.permits(p))hash+=p.key().hashCode();
        }
        if(t.attack!=null){
            var player=l.getServer().getPlayerList().getPlayer(t.leader);
            var contact=player==null?null:com.yourname.radaraddon.campaign.soldier.RadioSight.follow(player,t.attack);
            if(contact==null){
                t.attack=null;t.attackHull=0;note(t,"敌标消失，前往最后目击点");
            }else{
                t.attackHull=contact.getLong("hull");
                int x=contact.getInt("x"),z=contact.getInt("z");
                if(t.goal.distance(x,z)>3)t.goal=new RegionGoal(x,z,-1,-1);
            }
        }
        RegionGoal g=t.goal;
        boolean loaded=CampaignChunks.loaded(l,new BlockPos(g.x(),0,g.z()));
        if(t.leader!=null && g.sector()>=0 && CampaignCitySiege.sectorsOf(g.town())==null) {
            if(CampaignCitySiege.running(l,CampaignSavedData.get(l),g.town()))loaded=false;
            else {
                t.move(new RegionGoal(g.x(),g.z(),-1,-1),t.order);
                setDirty();
            }
        }
        helicopters.status(t,local,air);
        boolean virtual=t.leader!=null && !g.building() && !g.line() && g.sector()<0;
        boolean arrived=TeamPlanner.update(t,local,now,loaded,t.leader!=null,virtual?remoteFoot:Set.of());
        if(t.needsUpdate(now) || hash!=t.rosterHash) {
            t.rosterHash=hash;
            TeamPlanner.form(t,pool,Set.of(),now);
            helicopters.status(t,local,air);
            arrived=TeamPlanner.update(t,local,now,loaded,t.leader!=null,virtual?remoteFoot:Set.of());
            if(t.leader!=null && !t.individual)setDirty();
        }
        if(t.reselect)t.phase=t.routes.isEmpty()?"重新选择成员":"独立指挥";
        else if(t.leader!=null && !ready.contains(t.leader))t.phase="发起人离线";
        else if(t.attack!=null)t.phase="接敌中";
        else if(arrived && !(virtual && t.individual && remoteFoot.containsAll(t.selected)) && transit.forming(l,t,local)){
            t.phase=t.goal.line()?"调整站位":"等待队员";
            t.active.replaceAll((key,a)->new Assignment(a.goal(),a.waiting(),t.phase));
        }
        else if((t.individual || t.order==RegionTask.ADVANCE) && t.leader!=null && arrived && !transit.enRoute(t,local)) {
            boolean captured=CampaignCitySiege.holder(t.goal.town(),t.goal.sector())==SiegeCapture.OURS;
            if(t.complete(arrived,captured,()->next(t.goal))) {
                if(t.individual || t.order==RegionTask.ADVANCE) {
                    TeamPlanner.update(t,local,now,CampaignChunks.loaded(l,new BlockPos(t.goal.x(),0,t.goal.z())),true);
                    urgent=true;
                }
                setDirty();
            }
        } else if(arrived)t.phase=switch(t.order) {
            case RegionTask.GATHER -> "集结完成"; case RegionTask.RETURN -> "已撤回"; default -> "驻留";
        };
        if(!previous.equals(t.phase))note(t,t.phase+" "+t.active.size()+" 组");
    }

    private void publish(ServerLevel l) {
        Set<UUID> people=new HashSet<>();
        Set<Integer> sites=new HashSet<>();
        Set<String> old=new HashSet<>(goals.keySet());
        List<RegionTask> work=roster();
        helicopters.begin();
        for(RegionTask t:work)if(t.leader==null || enabled && ready.contains(t.leader))
            helicopters.issue(l,t,units,air,p->p.available() && t.permits(p) &&
                (p.owner()==null || ready.contains(p.owner()) && air.allowed(p.key(),t.team,t.iff)));
        helicopters.finish(l);
        transit.begin();
        for(RegionTask t:work)if(enabled && ready.contains(t.leader))transit.prepare(l,t,units,
            p->ready.contains(p.owner()) && air.allowed(p.key(),t.team,t.iff));
        work.sort(Comparator.comparingInt(t->t.individual && t.selected.iterator().next().startsWith("F")?1:0));
        for(RegionTask t:work)if(t.leader!=null && enabled && ready.contains(t.leader))
            transit.apply(l,t,units,helicopters.reserved,p->p.available() && t.permits(p) && ready.contains(p.owner()) && air.allowed(p.key(),t.team,t.iff));
        transit.finish(l);
        focus.clear();assault.clear();
        for(RegionTask t:work)if(t.leader==null || enabled && ready.contains(t.leader))for(var entry:t.active.entrySet()) {
            String key=entry.getKey();
            Participant p=units.get(key);
            if(p==null || !p.available() || !t.permits(p) || p.owner()!=null &&
                (!ready.contains(p.owner()) || !air.allowed(key,t.team,t.iff)))continue;
            if(t.attack!=null)focus.put(key,t);
            Assignment a=entry.getValue();
            if(a.waiting() && p.air())continue;
            // Refresh even if the new order targets the exact same coordinates.
            if(!a.waiting() && (t.allowsArmorPush() || t.attack!=null && t.attackHull>0))assault.add(key);
            else assault.remove(key);
            RegionGoal goal=a.goal();
            if(!remoteFoot.contains(key) && !goal.equals(t.goal) && !CampaignChunks.loaded(l,new BlockPos(goal.x(),0,goal.z())))goal=t.goal;
            Vec3 target=a.waiting()?new Vec3(p.x(),0,p.z()):new Vec3(goal.x()+.5,0,goal.z()+.5);
            Vec3 before=goals.get(key);
            old.remove(key);
            if(before!=null && before.distanceToSqr(target)<1)continue;
            goals.put(key,target); assigned.put(key,p);
            if(p.owner()!=null)people.add(p.owner());else sites.add(p.town());
        }
        for(String key:old) {
            goals.remove(key);
            Participant p=assigned.remove(key);
            if(p.owner()!=null && p.type()==Participant.FOOT)
                for(var s:RegionSquads.members(l,p))s.motion.cancel(s);
            if(p.owner()!=null)people.add(p.owner());else sites.add(p.town());
        }
        air.apply(goals);
        for(UUID owner:people) { FriendGroup.refreshOrder(l,owner); FriendlyArmor.refreshRegion(owner); }
        for(int site:sites)SiegeInfantry.applyRegion(l,site);
    }

    private String report(ServerLevel l,String action) {
        if(action.equals("off") || action.equals("on")) {
            enabled=action.equals("on"); setDirty(); urgent=true;
            if(!enabled) {
                for(RegionTask t:roster()) {t.active.clear();t.dirty=true;}
                campaign.clear(); pending.clear(); publish(l); air.clear();
            }
        }
        if(action.equals("clear")) {
            plans.clear(); campaign.clear(); pending.clear(); publish(l); air.clear(); setDirty(); urgent=true;
        }
        if(action.equals("trace"))return trace.isEmpty()?"暂无阶段变化":String.join("\n",trace);
        if(action.equals("perf")) {
            long[] snapshot=Arrays.copyOf(times,samples); Arrays.sort(snapshot);
            if(samples==0)return "尚无协同样本";
            return String.format(Locale.ROOT,"调度 %d 次，平均 %.3f ms，p95 %.3f ms，p99 %.3f ms，待处理 %d",
                samples,Arrays.stream(snapshot).average().orElse(0)/1e6,snapshot[(samples-1)*95/100]/1e6,
                snapshot[(samples-1)*99/100]/1e6,pending.size());
        }
        String status="区域协同"+(enabled?"开启":"关闭")+"，玩家 "+plans.size()+"，战役 "+campaign.size()+"，接令 "+goals.size();
        if(action.equals("groups")) {
            List<RegionTask> tasks=new ArrayList<>(plans.values()); tasks.addAll(campaign.values());
            for(RegionTask t:tasks)status+="\n"+t.id.toString().substring(0,6)+" "+t.phase+" "+t.goal.x()+","+t.goal.z()+" "+t.active.keySet();
        }
        return status;
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent e) {
        var root=Commands.literal("coordination").requires(s->s.hasPermission(2));
        for(String action:List.of("status","groups","trace","perf","clear","on","off"))
            root.then(Commands.literal(action).executes(ctx->{
                ServerLevel l=ctx.getSource().getServer().overworld();
                String result=get(l).report(l,action);
                ctx.getSource().sendSuccess(()->Component.literal(result),false);
                return 1;
            }));
        e.getDispatcher().register(Commands.literal("campaign").then(root));
    }
}
