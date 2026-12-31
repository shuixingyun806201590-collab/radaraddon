package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundNavGoto;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.GroundRoadNet;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.campaign.front.FrontPressure;
import com.yourname.radaraddon.campaign.soldier.FrontPlatoon;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Campaign-owned patrols. No runtime global index, force loads or duplicate deployments. */
final class CityRoadPatrols {
    static final int ENTER=700, EXIT=880, MAX_ACTIVE=6, MAX_LOCAL=2, LOCAL=1200;
    final CityRoadPatrol[] rows = new CityRoadPatrol[CampaignCityData.SLOTS];
    private final GroundRoadNet[] roads = new GroundRoadNet[CampaignCityData.ZONES];
    private int cursor;

    ListTag save(long now) {
        ListTag list = new ListTag();
        for (var p : rows) if (p!=null) list.add(p.save(now));
        return list;
    }

    void load(ListTag list,long now,ListTag unread) {
        var ids = new java.util.HashSet<UUID>();
        for (var entry : list) {
            try {
                var p = CityRoadPatrol.load((CompoundTag)entry,now);
                if (p.town<0 || p.town>=rows.length || rows[p.town]!=null || !ids.add(p.id))
                    throw new IllegalArgumentException("duplicate patrol");
                rows[p.town]=p;
            } catch (RuntimeException bad) { unread.add(entry.copy()); }
        }
    }

    private boolean room(CityRoadPatrol row) {
        int near=0,active=0;
        for (var p : rows) if (p!=null && p.active()) {
            if (++active>=MAX_ACTIVE) return false;
            if (Math.hypot(row.x-p.x,row.z-p.z)<LOCAL && ++near>=MAX_LOCAL) return false;
        }
        return true;
    }

    private static double distance(Vec3 a,Vec3 b) {
        return a==null || b==null ? Double.POSITIVE_INFINITY : Math.hypot(a.x-b.x,a.z-b.z);
    }

    private static ServerPlayer viewer(ServerLevel l,CityRoadPatrol p) {
        double best = p.active()?EXIT:ENTER;
        ServerPlayer observer = null;
        for (var player : l.players()) {
            if (com.yourname.radaraddon.vs2.FarCoordEntityGuard.isForgeFakePlayer(player) || !player.isAlive() || player.isSpectator()
                    || l.getServer().getPlayerList().getPlayer(player.getUUID())!=player) continue;
            Vec3 at=CampaignIntel.playerPos(player);
            double d=distance(at,p.pos());
            if (p.active()) {
                for (var tank : p.tanks) if (tank!=null && tank.id>0) {
                    var ship=VsPhysics.shipById(l,tank.id);
                    if (ship!=null) d=Math.min(d,distance(at,VsPhysics.worldPos(ship)));
                }
                if (p.troops!=null) for(int j=0;j<p.strength();j++) {
                    var soldier=p.troops.at(j);
                    if (soldier!=null && soldier.isAlive()) d=Math.min(d,distance(at,soldier.position()));
                }
            }
            if (d<best || !p.active() && d==best) { best=d; observer=player; }
        }
        return observer;
    }

    private static boolean aboard(ServerLevel l,CityRoadPatrol p) {
        for (var t:p.tanks) if (t!=null && aboard(l,t)) return true;
        return false;
    }

    static boolean aboard(ServerLevel l,FrontTank t) {
        // Assembly can have a rider before finished() copies the hull id into the patrol slot.
        long id=t.build==null?t.id:GroundTankSpawner.shipId(t.build);
        return id>0 && aboard(l,id);
    }

    static boolean aboard(ServerLevel l,long id) {
        for (var player:l.players()) if (player.isPassenger()
                && !com.yourname.radaraddon.vs2.FarCoordEntityGuard.isForgeFakePlayer(player)
                && l.getServer().getPlayerList().getPlayer(player.getUUID()) == player &&
                (VsPhysics.shipId(VsPhysics.seatedShip(player))==id || CampaignPlayerShip.of(player)==id)) return true;
        return false;
    }

    static boolean suspended(ServerLevel level,CampaignSavedData d,int town) {
        // A saved siege can precede the rebuilt city and its first siege tick.
        return CampaignCitySiege.besieged(town) || CampaignCitySiege.running(level,d,town);
    }

    void tick(ServerLevel level,CampaignSavedData d) {
        boolean running=d.enabled && d.initialized && !d.paused && !CampaignPacTest.active(d);
        if (!running && java.util.Arrays.stream(rows).noneMatch(p -> p!=null && p.active())) return;
        var cities=CampaignCityData.get(level);
        var siege=CampaignSiegeData.get(level);
        long clock=d.clock, now=level.getGameTime();
        boolean built=false;
        for (int k=0;k<rows.length;k++) {
            int i=(cursor+k)%rows.length;
            var p=rows[i];
            if ((p==null || !p.active()) && i%2 != (now/10)%2) continue;
            boolean exists=cities.state[i]==CampaignCityData.BUILT;
            boolean friendly=siege.taken.contains(i);
            boolean besieged=(exists || p!=null) && suspended(level,d,i);
            boolean changed=p!=null && (!exists || cities.seed[i]!=p.seed || friendly!=p.home);
            if (p!=null && (changed || p.retiring || !running || besieged)) {
                if (p.active()) {
                    if (!besieged && aboard(level,p)) {
                        if (p.troops!=null) p.troops.close();
                        p.troops=null;
                        for (var t:p.tanks) if (t!=null && t.present(level)) FriendlyArmor.frontExit(t);
                        continue;
                    }
                    withdraw(level,p,d);
                    if (p.active() || !changed) continue;
                }
                if (changed) { rows[i]=p=null; d.setDirty(); }
            }
            if (!running || !exists || besieged) continue;
            if (p!=null && p.state==CityPatrolState.WIPED) {
                if (clock<p.supply) continue;
                rows[i]=p=null;
            }
            if (p==null) {
                p=new CityRoadPatrol(i,cities.seed[i],UUID.randomUUID(),friendly,
                        cities.own[i]?cities.ex[i]:cities.x[i],cities.own[i]?cities.ez[i]:cities.z[i]);
                rows[i]=p;
                d.setDirty();
            }
            // Preserve the active operation's legacy pairing and never retype a deployed vehicle.
            if (!p.active()) {
                var defense=CampaignCitySiege.defense(level,i);
                if (defense==null) defense=CityDefense.forSite(i,OperationAtlas.site(cities,i));
                if(p.pair!=defense){
                    p.assign(defense);
                    RadarAddonMod.LOGGER.info("[CityPatrol] town={} {}={}+{} {}={}+{}",i,defense.first,p.model(0),
                            p.soldiers(0),defense.second,p.model(1),p.soldiers(1));
                    d.setDirty();
                }
            }
            if (p.wiped()) { wiped(level,p,d); continue; }
            int zone=i%roads.length;
            if (roads[zone]==null) roads[zone]=new GroundRoadNet();
            if (!p.road(level,roads[zone])) {
                if (p.active() && !aboard(level,p)) withdraw(level,p,d);
                continue;
            }
            var player=viewer(level,p);
            if (!p.active()) {
                if (now<p.retry || player==null || !room(p) || CityPatrolPads.surface(level,p.pos())==null) {
                    if (!level.players().isEmpty()) {
                        p.march(6);
                        d.setDirty();
                        if (now/10%60 == i%60 && RadarAddonMod.LOGGER.isDebugEnabled()) announce(p,"march");
                    }
                    continue;
                }
                // Keep the virtual point fixed for a full update after the observer arrives.
                p.retry=now+20;
                announce(p,"deploy");
            }
            if (p.troops==null) {
                long key=p.id.getLeastSignificantBits();
                p.troops=new FrontPlatoon(friendly,key,new FrontPressure(key),p.roster);
                if(p.pair!=null)p.troops.patrol(p.pair);
                else if (p.bionic) p.troops.bionicPatrol();
            }
            if(!friendly && player!=null && p.pair!=null && p.pair.has(CityCorps.AIR_ASSAULT))
                PatrolAir.request(level,d,p,player);
            p.troops.update(now,clock,p.strength());
            String team=player==null?null:TaovFactionBridge.teamKey(player);
            boolean combat=p.troops.contact(now), assembling=false;
            for (int j=0;j<2;j++) {
                var t=p.tanks[j];
                if (t==null) continue;
                boolean fielded=t.fielded;
                if (t.finished(level,true,player!=null && t.team.equals(team)?player.getUUID():t.owner,t.team,p.parked[j])) {
                    complete(d,p,j,t);
                    if (!fielded && p.parked[j]!=null) {
                        p.attempts++;
                        p.retry=Math.max(p.retry,now+20);
                    }
                    continue;
                }
                if (t.fielded) p.parked[j]=null;
                // A cold TAOV build can outlive the request cooldown. Space batches from completion too.
                if (!fielded && t.fielded) {
                    p.attempts=0;
                    p.retry=Math.max(p.retry,now+20);
                    // Keep the initial squad pads between the two hulls while the batches form.
                    p.formUntil=now+60;
                }
                assembling |= !t.present(level);
                combat |= "s50".equals(t.model)
                        ? com.yourname.radaraddon.limb.StalkerCore.patrolContact(level,t.id,t.token)
                        : GroundGuardCombat.engaged(level,t.id);
            }
            if (p.wiped()) { wiped(level,p,d); continue; }
            // A position measured during combat is used for interest, never for a straight virtual shortcut.
            if (combat) p.lastCombat=now;
            boolean engaged=now>=p.lastCombat && now-p.lastCombat<100;
            if (player==null && !engaged && !aboard(level,p)) { withdraw(level,p,d); continue; }
            p.state=engaged?CityPatrolState.ENGAGED:p.dir>0?CityPatrolState.PATROL:CityPatrolState.RETURNING;
            if (!built && !assembling && player!=null && now>=p.retry && (!friendly || team!=null && !team.isBlank())) {
                built=deploy(level,d,p,player,team==null?"gv_ground":team,now);
            }
            if (engaged) {
                for (var t:p.tanks) if (t!=null && t.present(level) && !t.approach.engaged()) {
                    if (GroundNavGoto.frontOrder(t.id)) GroundNavGoto.stop(t.id);
                    if (t.roadStart && !GroundNavGoto.active(t.id)) stopPatrol(t,now);
                    t.watch.reset();
                }
            } else if (!assembling && player!=null && (p.parked[0]==null || p.standby[0]) && (p.parked[1]==null || p.standby[1])
                    && (now>=p.formUntil || p.troops.count()>=p.soldiers(0)+p.soldiers(1))) follow(level,p,now);
            if (p.attempts>=8 && !engaged && !aboard(level,p)) {
                withdraw(level,p,d);
                p.attempts=0;
                if (!p.active()) { p.march(24); p.retry=now+60; }
            }
            d.setDirty();
        }
        cursor=(cursor+1)%rows.length;
    }

    private static void wiped(ServerLevel level,CityRoadPatrol p,CampaignSavedData d) {
        if (p.troops!=null) p.troops.close();
        p.troops=null;
        p.state=CityPatrolState.WIPED;
        p.supply=d.clock+CampaignSiegeData.frontInterval(level,p.town,p.home,
                Math.max(1200,d.config.ticks("reinforcement_cooldown")));
        announce(p,"wiped");
        d.setDirty();
    }

    private static void complete(CampaignSavedData d,CityRoadPatrol p,int j,FrontTank t) {
        if (t.lost) p.casualty(d,j,t);
        else if (t.parked!=null) p.parked[j]=t.parked;
        else if (t.restoring && t.fielded) {
            // A stale saved lease cannot claim a reused number. Preserve the last known service state.
            var parked=new FrontHull(p.home,BlockPos.containing(p.pos()),0);
            parked.service.copy(t.service);
            parked.loss=parked.service.loss()*FrontHull.MAX;
            p.parked[j]=parked;
        }
        p.tanks[j]=null;
    }

    private static boolean deploy(ServerLevel l,CampaignSavedData d,CityRoadPatrol p,ServerPlayer player,String team,long now) {
        for (int i=0;i<2;i++) {
            if(p.tanks[i]!=null || p.model(i).isEmpty() || d.clock<p.due[i])continue;
            d.encounters.ensureBound(l);
            if(!d.encounters.admitArmor())return false;
            if(!d.heavy.free(l,d,p.town,p.model(i))){p.standby[i]=true;continue;}
            if(p.parked[i]==null) {
                if(p.due[i]==0)continue;
                p.parked[i]=new FrontHull(p.home,BlockPos.containing(p.pos()),0);
            }
            p.standby[i]=false;
            p.retry=now+20;
            p.turn++;
            if (CityPatrolPads.build(l,d,p,i,player,team)) {
                announce(p,"armor "+i);
            } else if(CityHeavy.heavy(p.model(i))){
                p.standby[i]=true;
                p.due[i]=d.clock+200;
            } else p.attempts++;
            return true;
        }
        for (int k=0;k<2;k++) {
            int i=(p.turn+k)%2;
            for (int j=p.start(i);j<p.end(i);j++) {
                if (p.roster.replacement(j) || p.troops.at(j)!=null) continue;
                p.retry=now+20;
                p.turn++;
                if (CityPatrolPads.squad(l,p,i)) {
                    p.attempts=0;
                    announce(p,"squad "+i);
                } else if (p.troops.count()==0 && p.tanks[0]==null && p.tanks[1]==null) p.attempts++;
                return true;
            }
        }
        return false;
    }

    private static void follow(ServerLevel l,CityRoadPatrol p,long now) {
        Vec3 lead=null;
        for (var tank:p.tanks) if (tank!=null && tank.present(l)) {
            lead=VsPhysics.worldPos(VsPhysics.loadedShipById(l,tank.id));
            if (lead!=null) break;
        }
        if (lead==null) for(int i=0;i<p.strength();i++) {
            var s=p.troops.at(i);
            if (s!=null && s.isAlive()) {lead=s.position();break;}
        }
        if (lead==null || !CampaignIntel.inWorld(lead)) return;
        Vec3 from=p.point(p.next-p.dir);
        double along=lead.subtract(from).dot(p.axis());
        double length=distance(from,p.point(p.next));
        Vec3 projected=from.add(p.axis().scale(Math.max(0,Math.min(length,along))));
        p.x=projected.x;
        p.z=projected.z;
        if (distance(lead,p.point(p.next))<7 || along>=length) {
            p.turnAtEnd();
            p.nextOrder=0;
        }
        if (now<p.nextOrder) return;
        p.nextOrder=now+30;
        var axis=p.axis();
        var right=new Vec3(-axis.z,0,axis.x);
        Vec3 destination=p.point(p.next);
        // A nearly reached sampling point on a straight is not a stop. Never skip a bend or a turnaround.
        int ahead=p.next+p.dir;
        if (distance(destination,p.pos())<14 && ahead>=0 && ahead<p.route.length/2) {
            Vec3 following=p.point(ahead);
            if (following.subtract(destination).normalize().dot(axis)>.999) destination=following;
        }
        if (distance(destination,p.pos())>36) destination=p.pos().add(axis.scale(36));
        for(int j=0;j<2;j++) {
            var t=p.tanks[j];
            if (t==null || !t.present(l) || t.service.busy() || t.approach.engaged()) continue;
            if ("s50".equals(t.model)) {
                var pad=CityPatrolPads.surface(l,destination);
                if (pad!=null) com.yourname.radaraddon.limb.StalkerCore.patrolOrder(l,t.id,t.token,Vec3.atBottomCenterOf(pad.above()));
                continue;
            }
            Vec3 to=j==0 || p.tanks[0]==null ? destination : p.pos().subtract(axis.scale(23));
            order(l,t,to,now);
        }
        for(int i=0;i<p.strength();i++) {
            var s=p.troops.at(i);
            if (s==null || !s.isAlive()) continue;
            // Keep both marching columns outside the S50 foot sweep.
            int flank=p.wide() ? 13 : 7;
            boolean first=i<p.end(0);
            var at=p.pos().add(right.scale(first?flank:-flank)).subtract(axis.scale(6+2*(first?i:i-p.end(0))));
            if (p.tanks[0]==null && p.tanks[1]==null) at=destination.add(right.scale(first?5:-5));
            var pad=CityPatrolPads.surface(l,at);
            if (pad!=null) p.troops.movePost(s,pad.above());
        }
    }

    private static void stopPatrol(FrontTank t,long now) {
        var pilot=GroundPilots.pilot(t.id);
        if (pilot!=null && !pilot.hasDebugOrder()) GroundPilots.post(t.id,GroundDriveIntent.STOP,now);
        t.roadStart=false;
    }

    private static void order(ServerLevel l,FrontTank t,Vec3 to,long now) {
        var pilot=GroundPilots.pilot(t.id);
        boolean active=GroundNavGoto.active(t.id);
        if (pilot==null || pilot.hasDebugOrder() || active && !GroundNavGoto.frontOrder(t.id)) {
            t.roadStart=false;
            t.watch.reset();
            return;
        }
        Object ship=VsPhysics.loadedShipById(l,t.id);
        if (ship==null) return;
        Vec3 from=VsPhysics.worldPos(ship);
        double remaining=distance(from,to);
        if (!Double.isFinite(remaining) || remaining<5 || CityPatrolPads.surface(l,to)==null) {
            if ("n1000".equals(t.model) && remaining>=5)GroundGuardCombat.pin(l,t.id,200);
            if (active) GroundNavGoto.stop(t.id);
            stopPatrol(t,now);
            t.watch.reset();
            return;
        }
        if("n1000".equals(t.model) && GroundGuardCombat.fixed(l,t.id)){
            if(active)GroundNavGoto.stop(t.id);
            stopPatrol(t,now);t.watch.reset();return;
        }
        if (pilot.waitingForTraffic(now)) { t.watch.reset(); return; }
        var goal=BlockPos.containing(to);
        boolean changed=!goal.equals(t.goal);
        if (changed) t.watch.reset();
        boolean stalled=t.watch.stalled(now,remaining);
        if("n1000".equals(t.model) && (stalled || active && GroundNavGoto.needsRetry(t.id))){
            GroundGuardCombat.pin(l,t.id,240);
            if(active)GroundNavGoto.stop(t.id);
            stopPatrol(t,now);t.watch.reset();return;
        }
        if (active && !changed && !stalled && !GroundNavGoto.needsRetry(t.id)) return;
        if (pilot.lastState()==null || !VsPhysics.wake(ship) || VsPhysics.isStaticNow(ship)) return;
        // Wake a cold hull with a single checked launch. Hand the following leg back to GV-2.
        if ((!active && t.goal==null || stalled) && remaining>=9) {
            Vec3 direction=new Vec3(to.x-from.x,0,to.z-from.z).normalize();
            double yaw=pilot.lastState().yaw();
            Vec3 end=from.add(direction.scale(9));
            if (direction.x*Math.sin(yaw)-direction.z*Math.cos(yaw)>.97
                    && CityPatrolPads.straight(l,t.id,from,end,pilot.model())) {
                if (active) GroundNavGoto.stop(t.id);
                GroundPilots.reset(t.id);
                GroundPilots.post(t.id,GroundDriveIntent.toPoint(end.x,end.z,5),now);
                t.roadStart=true;
                t.goal=goal;
                t.watch.reset();
                return;
            }
        }
        t.roadStart=false;
        if (stalled && active && GroundNavGoto.recoverFront(t.id,to.x,to.z)) {
            t.watch.reset();
            return;
        }
        if (GroundNavGoto.approachFront(l,t.id,to.x,to.z,6)) {
            t.goal=goal;
            if (stalled) t.watch.reset();
        } else if("n1000".equals(t.model))GroundGuardCombat.pin(l,t.id,240);
    }

    private static void withdraw(ServerLevel l,CityRoadPatrol p,CampaignSavedData d) {
        p.retiring=true;
        if (p.troops!=null) { p.troops.close(); p.troops=null; }
        for (int j=0;j<2;j++) {
            var t=p.tanks[j];
            if (t==null) continue;
            // Keep only the occupied hull until its passengers leave.
            if (aboard(l,t)) {
                if (t.present(l)) FriendlyArmor.frontExit(t);
                continue;
            }
            if (t.finished(l,false,t.owner,t.team,p.parked[j])) complete(d,p,j,t);
        }
        if (!p.active()) {
            p.retiring=false;
            p.state=p.dir<0?CityPatrolState.RETURNING:CityPatrolState.PATROL;
            announce(p,"virtual");
        }
        d.setDirty();
    }

    private static void announce(CityRoadPatrol p,String operation) {
        RadarAddonMod.LOGGER.debug("[CityRoadPatrol] {} town={} id={} state={} pos={},{} tanks={}+{} squads={}/{}",
                operation,p.town,p.id,p.state,p.x,p.z,p.tanks[0]!=null,p.tanks[1]!=null,p.soldiers(0),p.soldiers(1));
    }
}
