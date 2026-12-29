package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.combat.NavalTargets;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One tactical controller regardless of chunk residency. Loaded launchers provide animation only. */
public final class CampaignBases {
    private CampaignBases(){}
    public static CampaignUnit at(Level world,BlockPos p){if(!(world instanceof ServerLevel l)||l.dimension()!=Level.OVERWORLD)return null;var d=CampaignSavedData.get(l);for(CampaignNode n:d.nodes.values()){UUID id=n.blocks.get(p);if(id!=null)return d.units.get(id);}return null;}
    public static CampaignUnit emitter(ServerLevel l,BlockPos p){if(l.dimension()!=Level.OVERWORLD)return null;for(CampaignUnit u:CampaignSavedData.get(l).units.values())if(u.kind==CampaignKind.RADAR&&!u.retired&&BlockPos.containing(u.pos).equals(p))return u;return null;}
    public static void tick(ServerLevel l,CampaignSavedData d,CampaignNode n){
        // A placement cut off by a crash: take back what was written and place again (it used to count the missing blocks as destroyed components).
        if(n.placing){n.diagnostic="placement_interrupted";for(var row:new ArrayList<>(n.blocks.entrySet()))if(CampaignChunks.loaded(l,row.getKey())&&!l.getBlockState(row.getKey()).isAir()&&!(l.getBlockState(row.getKey()).getBlock() instanceof FleetPartBlock))l.removeBlock(row.getKey(),false);
            n.blocks.clear();n.placing=false;n.placed=false;n.seatRetryAt=d.clock+SEAT_RETRY;d.setDirty();}
        if(!n.placed&&!n.disabled&&nearFlat(l,n.pos)<=Math.max(PLACE_DISTANCE,d.config.get("base_distance")))place(l,d,n,null);
        // A replaced component (CampaignRuntime.repairComponents) gets its blocks when a player next comes within placement range;
        // only its own pad is laid, the standing components are not touched.
        else if(n.placed&&!n.placing&&!n.disabled&&d.clock>=n.seatRetryAt&&nearFlat(l,n.pos)<=Math.max(PLACE_DISTANCE,d.config.get("base_distance"))){
            Set<CampaignUnit> missing=new LinkedHashSet<>();
            for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&u.alive()&&u.kind!=CampaignKind.ARMOR&&!n.blocks.containsValue(u.id)&&!CampaignFront.sideVehicle(u)&&!CampaignGroundTanks.owns(d,u))missing.add(u); // GV-5: armor uses ground AI (ground_ai=1), never laid as blocks // side-mission vehicles kilometres out: laid by the branch below when a player nears them
            // Vehicles (200-800 blocks out) are laid one at a time: one on bad ground must not hold up the pads or the others.
            Set<CampaignUnit> pads=new LinkedHashSet<>();CampaignUnit vehicle=null;
            for(CampaignUnit u:missing)if(!CampaignVehicles.vehicle(u.kind))pads.add(u);else if(vehicle==null)vehicle=u;
            if(!pads.isEmpty())place(l,d,n,pads);else if(vehicle!=null)place(l,d,n,Set.of(vehicle));
        }
        // Stronghold side-mission air defence (CampaignFront.spawnSide) hangs on this node but stands kilometres away: laid when a player nears the vehicle itself.
        if(n.placed&&!n.placing&&!n.disabled&&d.clock>=n.seatRetryAt)for(CampaignUnit u:d.units.values())
            if(u.node==n.id&&u.kind!=CampaignKind.ARMOR&&CampaignFront.sideVehicle(u)&&!CampaignSiegeTanks.siege(u)&&u.alive()&&!n.blocks.containsValue(u.id)&&nearFlat(l,u.pos)<=PLACE_DISTANCE){place(l,d,n,Set.of(u));break;} // PL-016 S5: a town defender (same group block) is a ground AI tank, never a block
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&!u.retired){
            BlockPos root=BlockPos.containing(u.pos);
            if(n.placed&&CampaignChunks.loaded(l,root)&&u.alive()&&n.blocks.containsKey(root)&&state(u)!=null&&!l.getBlockState(root).is(state(u).getBlock()))CampaignCombat.damage(l,u,u.hp,null);
            if(!u.alive()){destroy(l,d,u);continue;}
            if(u.kind==CampaignKind.PAC2||u.kind==CampaignKind.PAC3||u.kind==CampaignKind.ASM){if(CampaignChunks.loaded(l,root)&&l.getBlockEntity(root) instanceof FleetLauncherBlockEntity be)be.campaignAmmo(u.ammo);}
        }
        if (!CampaignIff.armed(n)) {
            for (CampaignUnit u : d.units.values()) if (u.node == n.id && !u.pending.isEmpty()) u.pending = new CompoundTag();
            n.lockShip=0;n.lockSince=-1;n.fireWhy=n.occupied>=0?"节点已占领，停止交战":"节点已毁（重建中）";
            return;
        }
        CampaignVehicles.tor(l,d,n);
        CampaignUnit radar=CampaignRuntime.component(d,n,CampaignKind.RADAR);if(radar==null||!radar.alive()||n.disabled){for(CampaignUnit u:d.units.values())if(u.node==n.id)u.pending=new CompoundTag();n.lockShip=0;n.lockSince=-1;n.fireWhy=n.disabled?"节点已毁（重建中）":n.depot()?"工兵补给点（不设防空）":"雷达已毁";return;}
        // Fixed components forget a hostile after lost_contact (the hostile flag bypasses the zone/envelope gate below).
        long lost=d.config.ticks("lost_contact");for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&u.hostile!=null&&d.clock-u.lastSeen>lost)u.hostile=null;
        // Emission control only reacts to anti-radiation missiles this radar has actually detected (CampaignEmcon).
        if(CampaignPacCycle.manages(n)&&CampaignPacCycle.state(n)!=CampaignPacCycle.READY){
            boolean on=CampaignPacCycle.radarOn(n,d.clock);if(radar.radiating!=on){radar.radiating=on;d.setDirty();}
            radar.restartAfter=d.clock+20;
        }else CampaignEmcon.tick(l,d,n,radar);
        BlockPos radarRoot=BlockPos.containing(radar.pos);if(CampaignChunks.loaded(l,radarRoot)&&l.getBlockEntity(radarRoot) instanceof com.yourname.radaraddon.array.ArrayCoreEntity be){var a=be.pose();float yaw=net.minecraft.util.Mth.wrapDegrees((float)(-90-(l.getGameTime()*1.8)%360));be.configure(new com.yourname.radaraddon.array.ArrayPose(a.yaw(),a.pitch(),a.roll(),a.x(),a.y(),a.z(),a.width(),a.height(),yaw,15),true);}
        double detect=n.coastal()?Math.max(FleetRound.PAC2.range,d.config.get("asm_range")):FleetRound.PAC2.range;
        var station=CampaignIff.station(l,radar);
        if(radar.radiating)for(ServerPlayer p:l.players()){
            if(!CampaignIff.hostile(l,d,n,station,p))continue;
            boolean hostile=d.units.values().stream().anyMatch(u->u.node==n.id&&p.getUUID().equals(u.hostile));
            // In the zone, or inside this node's own weapon envelope (where the HUD already warns; user 10-19).
            Vec3 pp=CampaignIntel.playerPos(p);CampaignRegion zone=CampaignRuntime.region(d,n);if(!hostile&&(zone==null||!zone.contains(pp.x,pp.z))&&!inEnvelope(l,d,n,p,pp))continue;
            if(CampaignIntel.enemySees(l,radar,p,detect)){
                if(!CampaignPacTest.active(d)||d.pacTestAir)d.air.report(l,d,n,p,pp);
                CampaignRuntime.engage(l,d,radar,p,true);
                for(CampaignUnit u:d.units.values())if(u.node==n.id&&u.alive())CampaignRuntime.engage(l,d,u,p,true);
            }
        }
        lock(l,d,n,radar);
        // Tor was ticked before the central-radar guard.
        // The emitter stays SEARCH: a TRACKING emitter told every RWR within 6 km it was locked. The lock itself is the targeted TRACK illumination from lock().
        RadiatingEmitterIndex.upsert(l,BlockPos.containing(radar.pos),radar.contact,RadiatingEmitterKind.SEARCH,radar.radiating);
        EmitterWatch.invalidate(l,BlockPos.containing(radar.pos));
        for(CampaignKind kind:new CampaignKind[]{CampaignKind.PAC3,CampaignKind.PAC2}){
            CampaignUnit launcher=CampaignRuntime.component(d,n,kind);if(launcher==null||!launcher.alive())continue;
            if(CampaignNuke.locked(d,n,launcher)){
                if(!launcher.pending.isEmpty()){launcher.pending=new CompoundTag();d.setDirty();}
                n.fireWhy="核污染期间重型发射架停用";
                continue;
            }
            if(!launcher.pending.isEmpty()){advance(l,d,launcher);continue;}
            // PAC-2 and PAC-3 share one slot per NODE, not one slot per launcher or target type.
            // Include opening lids as well as in-flight rounds, otherwise both launchers can queue on this tick.
            if(CampaignPacCycle.holdsFire(d,n,CampaignCombat.shots(l),null)){
                n.fireWhy=d.clock<n.pacNextLaunch?"PAC发射冷却："+((n.pacNextLaunch-d.clock+19)/20)+"秒":"PAC单发限制：上一枚仍在制导或等待发射";
                continue;
            }
            if(launcher.ammo<=0||d.clock<launcher.restartAfter||!radar.radiating)continue;
            // The legacy two-shot cap below is retained only for non-PAC nodes.
            long active=CampaignCombat.shots(l).stream().filter(s->s.source==launcher.contact&&!s.ended&&s.intercept==null).count();
            UUID incoming=null;long ship=0;
            // PAC-3 engages one incoming missile at a time (user 10-19): no new intercept while one is in flight; take the soonest arrival.
            boolean intercepting=CampaignCombat.shots(l).stream().anyMatch(s->s.source==launcher.contact&&!s.ended&&s.intercept!=null
                &&(!CampaignPacCycle.manages(n)||!s.pacReleased)&&ActiveMissileIndex.resolve(l,s.intercept)!=null);
            double soonest=Double.POSITIVE_INFINITY;
            if(kind==CampaignKind.PAC3&&!intercepting)for(var contact:ActiveMissileIndex.query(l,radar.pos,3000)){
                Entity e=ActiveMissileIndex.resolve(l,contact.id());if(!CampaignIff.interceptable(l,radar,e))continue;
                Vec3 pos=com.yourname.radaraddon.flight.MunitionKinematics.worldPos(e),velocity=com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(e);
                double speed=velocity.lengthSqr();if(speed<1e-6)continue;double eta=radar.pos.subtract(pos).dot(velocity)/speed;if(eta<=0||eta>600||eta>=soonest||pos.add(velocity.scale(eta)).distanceToSqr(radar.pos)>600*600)continue;if(!CampaignCombat.canDetectMissile(l,radar,e))continue;incoming=e.getUUID();soonest=eta;
            }
            // Missiles lock VS vehicles only, never a person; a launch at one waits until the lock has shown on its RWR for LOCK_LEAD (user 10-19).
            // Shoot-look-shoot: one round at a vehicle per SALVO_GAP for the whole node (PAC-2 and PAC-3 used to launch on the same tick).
            if(incoming==null&&(CampaignPacCycle.manages(n)||active<2)&&d.clock-n.lastSalvo>=SALVO_GAP&&fireReady(d,n,n.lockShip,PAC_LEAD))ship=n.lockShip;
            if(ship==0&&incoming==null)continue;
            Projectile arrow=FleetLaunch.create(l,kind==CampaignKind.PAC3?FleetRound.PAC3_MSE:FleetRound.PAC2);if(arrow==null)continue;
            arrow.getPersistentData().putLong("CampaignSource",launcher.contact);arrow.getPersistentData().putLong("target_ship",ship);if(incoming!=null)arrow.getPersistentData().putUUID("CampaignIntercept",incoming);
            if(ship!=0)n.lastSalvo=d.clock;
            launcher.pending=new CompoundTag();arrow.save(launcher.pending);launcher.pendingAt=d.clock;launcher.restartAfter=d.clock+(kind==CampaignKind.PAC3?FleetLauncherKind.PATRIOT_PAC3_MSE:FleetLauncherKind.PATRIOT_PAC2).openTicks;
            BlockPos root=BlockPos.containing(launcher.pos);
            // The launcher animation only runs where block entities tick; elsewhere (border chunks, unplaced node) the launch is logical.
            if(n.placed&&l.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(root))&&l.getBlockEntity(root) instanceof FleetLauncherBlockEntity be){if(!be.requestCampaign(arrow)){launcher.pending=new CompoundTag();launcher.restartAfter=d.clock+40;}}
        }
        coastal(l,d,n,radar);
    }
    /** 岸舰导弹：火控锁定满 LOCK_LEAD、目标载具在水面且在射程内 → 每车一次一发，间隔 ASM_GAP。 */
    static final long ASM_GAP=200;
    static final double ASM_LAUNCH_SPEED=1.2;
    /** ONIKS_TWIN 发射筒结构顶（FleetFootprint maxY 9 → 方块顶 +10）。 */
    static final int ASM_STRUCTURE_TOP=10;
    private static void coastal(ServerLevel l,CampaignSavedData d,CampaignNode n,CampaignUnit radar){
        if(!n.coastal()||!fireReady(d,n,n.lockShip,COASTAL_LEAD))return;
        long ship=n.lockShip;Vec3 aim=track(l,d,n,ship);if(aim==null){n.fireWhy="已锁定，等航迹";return;}double range=d.config.get("asm_range");
        String hold=null;
        for(CampaignUnit u:d.units.values()){
            if(u.node!=n.id||u.kind!=CampaignKind.ASM||!u.alive())continue;
            if(CampaignNuke.locked(d,n,u)){hold="核污染期间岸舰发射架停用";continue;}
            if(u.ammo<=0){if(hold==null)hold="发射车没弹";continue;}
            if(d.clock<u.restartAfter){hold="发射车装填 "+(u.restartAfter-d.clock+19)/20+" 秒";continue;}
            if(d.clock-n.lastSalvo<SALVO_GAP){hold="两车错开发射";break;} // the two launchers alternate instead of launching together
            if(u.pos.distanceToSqr(aim)>range*range){hold="目标在该车射程外";continue;}
            if(CampaignCombat.shots(l).stream().anyMatch(s->s.source==u.contact&&!s.ended)){hold="该车导弹还在飞";continue;}
            hold=null;
            Projectile arrow=FleetLaunch.create(l,FleetRound.ONIKS);if(arrow==null)continue;
            Vec3 to=aim.subtract(u.pos),flat=new Vec3(to.x,0,to.z);flat=flat.lengthSqr()<1?new Vec3(0,0,1):flat.normalize();
            Vec3 dir=new Vec3(flat.x*.35,1,flat.z*.35).normalize(); // near-vertical canister launch, then pitch over toward the sea
            arrow.setPos(launchPoint(l,u));arrow.setDeltaMovement(dir.scale(ASM_LAUNCH_SPEED));FleetFlight.initialize(arrow,dir);
            arrow.getPersistentData().putDouble("fadongji",com.yourname.radaraddon.BombDropSafe.CRUISE_MOTOR_TICKS);
            arrow.getPersistentData().putLong("CampaignSource",u.contact);arrow.getPersistentData().putLong("target_ship",ship);
            // Salvo lanes: the node's launchers alternate left/right so the two rounds approach on separate paths (CampaignCombat.skim).
            long rank=d.units.values().stream().filter(o->o.node==n.id&&o.kind==CampaignKind.ASM&&o.contact<u.contact).count();arrow.getPersistentData().putInt("CampaignLane",rank%2==0?1:-1);
            if(!CampaignCombat.adopt(l,arrow)){u.restartAfter=d.clock+40;continue;}
            CampaignCombat.seedTrack(l,arrow.getUUID(),aim,d.clock);
            u.ammo=Math.max(0,u.ammo-1);u.restartAfter=d.clock+ASM_GAP;n.lastSalvo=d.clock;n.fireWhy="已发射";d.setDirty();
            CampaignLaunchFx.coldLaunch(l,u.pos.x,u.pos.y+ASM_STRUCTURE_TOP,u.pos.z);
        }
        if(hold!=null&&!"已发射".equals(n.fireWhy))n.fireWhy="已锁定，未发射："+hold;
    }
    /** 发射点在发射筒口正上方、整枚弹体离开结构：原来生成在 5 格高处（结构 10 格高），第一步就撞上自己的发射架（10-19）。 */
    static Vec3 launchPoint(ServerLevel l,CampaignUnit u){
        BlockPos root=BlockPos.containing(u.pos);int cell=Math.floorMod(u.ammo,2);
        Vec3 mouth=Vec3.atBottomCenterOf(root).add(FleetLaunchGeometry.rotate(FleetLaunchGeometry.offset(FleetLauncherKind.ONIKS_TWIN,cell),launcherFacing(l,root)));
        return new Vec3(mouth.x,root.getY()+ASM_STRUCTURE_TOP+FleetRound.ONIKS.halfLength()+1.5,mouth.z);
    }
    /** 火控锁定提前量（用户 10-19）：锁定在目标 RWR 上至少亮 5 秒才发射；航迹超过 TRACK_FRESH 没更新就算丢。 */
    public static final long LOCK_LEAD=60,TRACK_FRESH=80;
    /** 航迹短暂中断（这么多 tick 内同一目标重新捕获）不重新计锁定时间：原来一次中断就从头再等。 */
    static final long LOCK_MEMORY=100;
    public static boolean fireReady(CampaignSavedData d,CampaignNode n,long ship,long lead){return CampaignIff.armed(n)&&ship!=0&&n.lockShip==ship&&n.lockSince>=0&&d.clock-n.lockSince>=lead&&d.clock>=n.lockSeen&&d.clock-n.lockSeen<20;}
    /** 锁定后 3 秒发射（用户 10-19：PAC 与岸舰都是 3 秒）。 */
    static final long COASTAL_LEAD=LOCK_LEAD;
    /** PAC 先开盖 29 tick 再出弹：提前一个节点 tick 下令，导弹约 3.5 秒离架。 */
    static final long PAC_LEAD=LOCK_LEAD-20;
    /** 同节点对载具两次发射的最小间隔（tick）。 */
    static final long SALVO_GAP=20; // 1 s between the node's launchers (user 10-19); a campaign burst no longer sets off its own rounds anyway
    /** 本节点武器包线：岸舰 = 任一发射车 asm_range 内且目标在水面；防空 = 任一 PAC 发射架 threat_pac 内。 */
    static boolean inEnvelope(ServerLevel l,CampaignSavedData d,CampaignNode n,ServerPlayer p,Vec3 pp){
        long ship=CampaignIntel.playerShip(p);
        if(!CampaignIff.armed(n)||ship==0)return false;
        if(n.coastal()){if(!NavalTargets.surface(l,ship))return false;double r=d.config.get("asm_range");
            for(CampaignUnit u:d.units.values())if(u.node==n.id&&u.kind==CampaignKind.ASM&&u.alive()&&u.pos.distanceToSqr(pp)<=r*r)return true;return false;}
        if(!CampaignIntel.airborne(l,p))return false; // PAC engages aircraft only; only surface ships belong to coastal batteries
        double r=d.config.get("threat_pac");
        for(CampaignKind k:new CampaignKind[]{CampaignKind.PAC2,CampaignKind.PAC3}){CampaignUnit u=CampaignRuntime.component(d,n,k);if(u!=null&&u.alive()&&u.pos.distanceToSqr(pp)<=r*r)return true;}
        return false;
    }
    /**
     * 目标载具的最新航迹：本节点雷达；岸舰阵地另外接收同控制区任何正在跟踪它的单位（数据链，雷达被海岸地形挡住也能打）。
     * 没有新鲜航迹返回 null。
     */
    static Vec3 track(ServerLevel l,CampaignSavedData d,CampaignNode n,long ship){
        if(n==null||ship==0)return null;
        if (!n.coastal()) {
            CampaignUnit radar=CampaignRuntime.component(d,n,CampaignKind.RADAR);
            if (radar==null||!radar.alive()||!radar.radiating) return null;
            var echo=CampaignSamRadar.channel(radar,ship);
            return echo.fresh(d.clock) ? echo.position : null;
        }
        CampaignUnit best=null;
        for(CampaignUnit u:d.units.values()){
            // Only real sensors (radars and aircraft/ships with their own radar) and only real sightings (trackSeen, not a damage-report lastSeen).
            if(!u.alive()||!u.radiating||u.hostile==null||d.clock-u.trackSeen>=TRACK_FRESH||!(u.kind==CampaignKind.RADAR||u.kind.mobile()))continue;
            if(!(u.node==n.id&&u.kind==CampaignKind.RADAR)&&!(n.coastal()&&CampaignRuntime.zoneOf(d,u.node)==n.zone))continue;
            ServerPlayer p=l.getServer().getPlayerList().getPlayer(u.hostile);if(p==null||p.serverLevel()!=l||CampaignIntel.playerShip(p)!=ship)continue;
            if(best==null||u.trackSeen>best.trackSeen)best=u;
        }
        return best==null?null:best.lastKnown;
    }
    /** 每节点 tick（20 tick）：选锁定目标并向目标载具发 TRACK 照射（RWR 显示被锁），不满足时记下原因。 */
    private static void lock(ServerLevel l,CampaignSavedData d,CampaignNode n,CampaignUnit radar){
        var station=CampaignIff.station(l,radar);
        if (!CampaignIff.armed(n)) { n.lockShip=0; n.lockSince=-1; return; }
        // A friendly or beached contact is not a short tracking gap. Never reuse its lock timer.
        if (n.lockShip!=0 && (CampaignIff.protectedHull(l,d,station,n.lockShip)
                || n.coastal() && !NavalTargets.surface(l,n.lockShip))) {
            n.lockShip=0;n.lockSince=-1;
        }
        long ship=0;Vec3 at=null;String why=radar.radiating?"无目标":"雷达关机（躲反辐射）";double best=Double.MAX_VALUE;
        boolean armed=n.coastal()?d.units.values().stream().anyMatch(u->u.node==n.id&&u.kind==CampaignKind.ASM&&u.alive()&&u.ammo>0)
            :CampaignRuntime.componentAlive(d,n,CampaignKind.PAC2)||CampaignRuntime.componentAlive(d,n,CampaignKind.PAC3);
        if(radar.radiating&&!armed)why=n.coastal()?"发射车没弹（等补给）":"发射架已毁";
        if(radar.radiating&&armed)for(ServerPlayer p:l.players()){
            if(!CampaignIff.hostile(l,d,n,station,p))continue;long target=CampaignIntel.playerShip(p);Vec3 pp=CampaignIntel.playerPos(p);double dist=pp.distanceToSqr(radar.pos);
            String reason;Vec3 seen=null;
            if(target==0)reason="目标不在 VS 载具里（导弹只锁载具）";
            else if((seen=track(l,d,n,target))==null)reason="雷达没有你的航迹";
            else if(n.coastal()&&!NavalTargets.surface(l,target))reason="未确认水面舰船（岸舰导弹仅攻击水面目标）";
            else if(!n.coastal()&&!CampaignIntel.airborne(l,p))reason="目标不在空中（PAC 只打飞机）";
            else if(!inEnvelope(l,d,n,p,pp))reason="目标在射程外";
            else reason=null;
            // Keep the current lock while it stays valid (two players crossing distances used to reset it forever); otherwise the nearest.
            if(reason==null){if(ship==0||ship!=n.lockShip&&(target==n.lockShip||dist<best)){best=dist;ship=target;at=seen;}}
            else if(ship==0&&dist<best){best=dist;why=reason;}
        }
        if(ship==0 && radar.radiating && armed && CampaignPacCycle.manages(n)
                && CampaignPacCycle.radarOn(n,d.clock) && !n.disabled && n.occupied<0){
            var transport=CampaignLift.target(l,radar.pos,d.config.get("threat_pac"),n.lockShip);
            if(transport!=null&&!CampaignIff.protectedHull(l,d,station,transport.contact)
                    && CampaignSamRadar.lift(l,d,radar,transport)){
                ship=transport.contact;
                at=CampaignSamRadar.channel(radar,ship).position;
            }
        }
        if(ship==0){
            // Brief track gap on the same vehicle: keep the lock timer (no pulse, no launch) instead of starting the wait over.
            if(n.lockShip!=0&&d.clock-n.lockSeen<=LOCK_MEMORY){n.fireWhy="航迹短暂中断（"+why+"）";return;}
            n.lockShip=0;n.lockSince=-1;n.fireWhy=why;return;}
        if(n.lockShip!=ship){n.lockShip=ship;n.lockSince=d.clock;}
        n.lockSeen=n.coastal()?d.clock:CampaignSamRadar.channel(radar,ship).measured;
        long held=d.clock-n.lockSince;n.fireWhy=held<LOCK_LEAD?"锁定中 "+held/20+"/"+LOCK_LEAD/20+" 秒":"已锁定，可发射";
        Vec3 to=at.subtract(radar.pos);
        com.yourname.radaraddon.radar.SensorIlluminateIndex.publish(l,ship,radar.contact,com.yourname.radaraddon.sensor.IlluminateKind.TRACK,Math.toDegrees(Math.atan2(to.z,to.x)),1f);
        for(ServerPlayer crew:l.players())if(CampaignIntel.playerShip(crew)==ship)CampaignThreats.locked(crew,l.getGameTime()); // HUD LCK for everyone aboard
    }
    private static void advance(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        BlockPos root=BlockPos.containing(u.pos);
        var lk=u.kind==CampaignKind.PAC3?FleetLauncherKind.PATRIOT_PAC3_MSE:FleetLauncherKind.PATRIOT_PAC2;
        // A busy launcher animates the launch; one whose block entity stopped ticking times out to the logical launch (the BE then cancels on the UUID check).
        if(l.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(root))&&l.getBlockEntity(root) instanceof FleetLauncherBlockEntity be&&be.busy()&&d.clock-u.pendingAt<=lk.openTicks+60)return;
        if(d.clock<u.restartAfter)return;
        Entity entity=EntityType.loadEntityRecursive(u.pending,l,e->e);if(!(entity instanceof Projectile p)){u.pending=new CompoundTag();u.diagnostic="invalid_pending_shot";return;}
        CampaignUnit radar=CampaignRuntime.component(d,d.nodes.get(u.node),CampaignKind.RADAR);
        if(radar==null||!radar.alive()||!radar.radiating){u.pending=new CompoundTag();return;}
        var kind=u.kind==CampaignKind.PAC3?FleetLauncherKind.PATRIOT_PAC3_MSE:FleetLauncherKind.PATRIOT_PAC2;var spec=SamCatalog.get(kind);int cell=Math.floorMod(kind.cells-u.ammo,kind.cells);
        Direction facing=launcherFacing(l,root);
        Vec3 dir=FleetLaunchGeometry.rotate(spec.direction(cell),facing);p.setPos(u.pos.add(.5,0,.5).add(FleetLaunchGeometry.rotate(spec.center(cell),facing)));p.setDeltaMovement(dir.scale(spec.speed(cell)));FleetFlight.initialize((net.minecraft.world.entity.projectile.AbstractArrow)p,dir);
        p.getPersistentData().putDouble("fadongji",com.yourname.radaraddon.BombDropSafe.CRUISE_MOTOR_TICKS);
        if(!authorized(l,p)){u.pending=new CompoundTag();u.restartAfter=d.clock+20;return;} // target gone/lock lost: drop it, no ammo spent
        if(CampaignCombat.adopt(l,p))confirmed(l,p);
    }
    public static boolean authorized(ServerLevel l, CompoundTag arrow){
        var pd=arrow.getCompound("ForgeData");CampaignUnit u=CampaignRuntime.unit(l,pd.getLong("CampaignSource"));
        if(u==null||!u.alive()||u.ammo<=0||u.pending.isEmpty()||!arrow.hasUUID("UUID")||!u.pending.hasUUID("UUID"))return false;
        CampaignSavedData d=CampaignSavedData.get(l);CampaignUnit radar=CampaignRuntime.component(d,d.nodes.get(u.node),CampaignKind.RADAR);
        if(d.paused||radar==null||!radar.alive()||!radar.radiating||!arrow.getUUID("UUID").equals(u.pending.getUUID("UUID")))return false;
        // Re-check at the actual launch, since two previously queued lids or a server reload can bypass tick-time selection.
        CampaignNode n=d.nodes.get(u.node);
        if(!CampaignIff.armed(n)||CampaignNuke.locked(d,n,u))return false;
        if(CampaignPacCycle.holdsFire(d,n,CampaignCombat.shots(l),arrow.getUUID("UUID")))return false;
        // Still worth launching: an intercept needs its incoming missile alive; a shot at a vehicle needs the node's lock still on it.
        if(pd.hasUUID("CampaignIntercept")){
            Entity incoming=ActiveMissileIndex.resolve(l,pd.getUUID("CampaignIntercept"));
            return CampaignIff.interceptable(l,radar,incoming) && CampaignCombat.confirmIncoming(l,radar,incoming);
        }
        return n.lockShip!=0&&n.lockShip==pd.getLong("target_ship")
                && CampaignSamRadar.channel(radar,n.lockShip).fresh(d.clock)
                && !CampaignIff.protectedHull(l,d,CampaignIff.station(l,radar),n.lockShip);
    }
    public static boolean authorized(ServerLevel l,Entity missile){CompoundTag t=new CompoundTag();missile.save(t);return authorized(l,t);}
    public static void confirmed(ServerLevel l,Entity missile){var d=CampaignSavedData.get(l);CampaignUnit u=CampaignRuntime.unit(l,missile.getPersistentData().getLong("CampaignSource"));if(u==null||u.pending.isEmpty()||!u.pending.hasUUID("UUID")||!u.pending.getUUID("UUID").equals(missile.getUUID()))return;
        if(CampaignPacCycle.launcher(u.kind))CampaignPacCycle.launched(d,d.nodes.get(u.node));
        u.ammo=Math.max(0,u.ammo-1);u.pending=new CompoundTag();u.restartAfter=d.clock+100;CampaignPacCycle.tick(d,d.nodes.get(u.node));d.setDirty();}
    /** 发射架朝向：四个水平方向里，前方 48 格内地形最低（最开阔）的那个；区块没加载的方向不选。 */
    static Direction openFacing(ServerLevel l,BlockPos root){return openFacing(l,root,2);}
    static Direction openFacing(ServerLevel l,BlockPos root,int preferred){
        Direction[] directions={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};double[] rise=new double[4];boolean[] known={true,true,true,true};
        for(int q=0;q<4;q++)for(int k=8;k<=48;k+=8){BlockPos c=root.relative(directions[q],k);
            if(!CampaignChunks.loaded(l,c)){known[q]=false;break;}
            rise[q]=Math.max(rise[q],(l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,c.getX(),c.getZ())-root.getY())/(double)k);
        }
        return directions[CampaignBatteryLayout.facing(rise,known,preferred)];
    }
    static int preferredFacing(ServerLevel l,CampaignSavedData d,CampaignNode n,CampaignUnit u){
        // Only a component newly created by the dispersed layout has an optional heading. Old units and vehicle roles retain legacy ties.
        return CampaignVillageData.get(l).batteryHeadings.getOrDefault(u.contact,2);
    }
    static Direction componentFacing(ServerLevel l,BlockPos root,int fallback){
        if(CampaignChunks.loaded(l,root)){BlockState s=l.getBlockState(root);if(s.hasProperty(FleetLauncherBlock.FACING))return s.getValue(FleetLauncherBlock.FACING);}
        return new Direction[]{Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST}[Math.floorMod(fallback,4)];
    }
    /** 已放置发射架的实际朝向（发射几何跟着它转）；没放置/未加载时按南。 */
    static Direction launcherFacing(ServerLevel l,BlockPos root){
        if(CampaignChunks.loaded(l,root)){BlockState s=l.getBlockState(root);if(s.getBlock() instanceof FleetLauncherBlock&&s.hasProperty(FleetLauncherBlock.FACING))return s.getValue(FleetLauncherBlock.FACING);}
        return Direction.SOUTH;
    }
    /** 布置距离（水平）：飞机在节点上空高处也算到了；旧档 base_distance 更大时取大的。 */
    static final double PLACE_DISTANCE=1000;
    /** 地基最多往下填多深。 */
    static final int FOUNDATION_DEPTH=8;
    static double nearFlat(ServerLevel l,Vec3 p){double best=Double.POSITIVE_INFINITY;for(ServerPlayer pl:l.players())if(!pl.isSpectator()){Vec3 q=CampaignIntel.playerPos(pl);best=Math.min(best,Math.hypot(q.x-p.x,q.z-p.z));}return best;}
    /** 场地上可以清掉的自然方块（树、草、雪、土石）；带方块实体或其他方块一律视为玩家的东西，不动。 */
    static boolean clearable(BlockState s){
        if(s.isAir()||s.canBeReplaced())return true;
        if(s.getBlock() instanceof CampaignVehicleBlock)return true; // an old vehicle wreck on the pad of its replacement
        if(s.is(Blocks.BEE_NEST))return true;                       // natural, though it carries a block entity
        if(s.hasBlockEntity()||s.is(Blocks.BEDROCK)||s.is(Blocks.BARRIER))return false; // containers/machines, unbreakables
        if(s.is(net.minecraft.tags.BlockTags.LOGS)||s.is(net.minecraft.tags.BlockTags.LEAVES))return true;
        // Natural terrain and plants from any mod (modpacks add their own flowers, bushes, stones): tags first, namespace check below only for the rest.
        if(s.is(net.minecraft.tags.BlockTags.REPLACEABLE)||s.is(net.minecraft.tags.BlockTags.FLOWERS)||s.is(net.minecraft.tags.BlockTags.SAPLINGS)||s.is(net.minecraft.tags.BlockTags.DIRT)
            ||s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)||s.is(net.minecraft.tags.BlockTags.SNOW)||s.is(net.minecraft.tags.BlockTags.ICE)||s.is(net.minecraft.tags.BlockTags.SAND)
            ||s.is(net.minecraftforge.common.Tags.Blocks.GRAVEL)||s.is(net.minecraftforge.common.Tags.Blocks.ORES))return true;
        // Typical building blocks are left alone even this far from players' homes.
        if(s.is(net.minecraft.tags.BlockTags.PLANKS)||s.is(net.minecraft.tags.BlockTags.WOOL)||s.is(net.minecraft.tags.BlockTags.STAIRS)||s.is(net.minecraft.tags.BlockTags.SLABS)
            ||s.is(net.minecraft.tags.BlockTags.WALLS)||s.is(net.minecraft.tags.BlockTags.FENCES)||s.is(net.minecraft.tags.BlockTags.DOORS)||s.is(net.minecraft.tags.BlockTags.TRAPDOORS)
            ||s.is(net.minecraftforge.common.Tags.Blocks.GLASS)||s.is(net.minecraftforge.common.Tags.Blocks.GLASS_PANES))return false;
        // N-1 (log 10-31: node 2 moved back and forth between two sites every 14 s): other mods' natural stone, ores, deposits, plants
        // and tree parts are terrain here as on the roads (CampaignNatural, worldgen tags and plant base classes; no block entity here)
        if(CampaignNatural.groundOrDeposit(s)||CampaignNatural.plant(s)||CampaignNatural.treeName(s))return true;
        var key=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock());
        if(key==null||!"minecraft".equals(key.getNamespace()))return false;  // other mods' blocks are someone's build
        String id=key.getPath();
        return !(id.contains("concrete")||id.contains("brick")||id.contains("glass")||id.contains("polished")||id.contains("smooth")||id.contains("cut_")||id.contains("chiseled")||id.contains("lamp")||id.contains("lantern")||id.contains("rail"));
    }
    /** 真实地表：从无叶高度图往下穿过树干/树叶/草，落到地面上一格。 */
    static int ground(ServerLevel l,int x,int z){
        int y=l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
        while(y>l.getMinBuildHeight()+1){BlockState b=l.getBlockState(new BlockPos(x,y-1,z));
            if(b.is(net.minecraft.tags.BlockTags.LOGS)||b.is(net.minecraft.tags.BlockTags.LEAVES)||(b.canBeReplaced()&&b.getFluidState().isEmpty())||CampaignRoadGround.tallPlant(b))y--;else break;} // RD-11: bamboo, cane, cactus are no ground
        return y;
    }
    /** 部件落位搜索：步长 4 格、最多 5 圈（±20 格）；整轮失败后 SEAT_RETRY tick 再试（扫描不便宜）。 */
    static final int SEAT_STEP=4,SEAT_RINGS=5;static final long SEAT_RETRY=100;
    /** 7×7 地基下或根格有水 → site_water；场地内有不可清的方块 → site_obstructed@坐标 方块ID；可用返回 null。 */
    static String siteProblem(ServerLevel l,BlockPos root,int radius){
        // CNV-1: bounded cut/fill, not a ten-block-deep square shaved out of a hillside.
        int low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
            if(!CampaignChunks.loaded(l,root.offset(x,0,z)))return "site_chunks_not_ready";
            if(CampaignRoadQuery.isPlanned(l,root.getX()+x,root.getZ()+z)||CampaignRoadQuery.isRoad(l,root.getX()+x,root.getZ()+z))return "site_road";
            int y=ground(l,root.getX()+x,root.getZ()+z);low=Math.min(low,y);high=Math.max(high,y);
        }
        if(!CampaignVillageLayout.weaponPad(low,high,root.getY()))return "site_slope";
        // Shallow water/marsh/ice is fine: the foundation fills up to FOUNDATION_DEPTH below the pad. Only water too deep to fill (or on the pad itself) rejects.
        for(int x=-3;x<=3;x+=3)for(int z=-3;z<=3;z+=3){
            if(wet(l,root.offset(x,0,z)))return "site_water";
            int depth=0;while(depth<FOUNDATION_DEPTH&&wet(l,root.offset(x,-1-depth,z)))depth++;
            if(depth>=FOUNDATION_DEPTH)return "site_water";
        }
        for(BlockPos p:BlockPos.betweenClosed(root.offset(-radius,0,-radius),root.offset(radius,9,radius)))
            if(CampaignVillages.owns(l,p)||!clearable(l.getBlockState(p)))return "site_obstructed@"+p.toShortString()+" "+net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(l.getBlockState(p).getBlock());
        return null;
    }
    static boolean wet(ServerLevel l,BlockPos p){return !l.getFluidState(p).isEmpty()||l.getBlockState(p).is(net.minecraft.tags.BlockTags.ICE);}
    /** 部件水平半宽：Patriot 发射架结构最远 6 格（随朝向旋转），其余按 7×7 地基半宽 3。地基/结构之间至少隔一格。 */
    static int extent(CampaignKind k){return k==CampaignKind.PAC2||k==CampaignKind.PAC3||k==CampaignKind.SMERCH?7:k==CampaignKind.RADAR||CampaignVehicles.vehicle(k)?4:3;} // the Smerch is 12.3 long, parked any way round
    /** Cleared pad radius round a component (the radar's array, the long Smerch: 8). */
    static int padRadius(CampaignKind k){return k==CampaignKind.RADAR||k==CampaignKind.SMERCH?8:6;}
    private static boolean overlaps(BlockPos r,CampaignKind kind,Map<CampaignUnit,BlockPos> roots){
        for(var e:roots.entrySet()){BlockPos o=e.getValue();if(Math.max(Math.abs(o.getX()-r.getX()),Math.abs(o.getZ()-r.getZ()))<=extent(kind)+extent(e.getKey().kind))return true;}
        return false;
    }
    /** 整轮落位失败多少次后整个节点换址（CampaignRuntime.relocate）。 */
    static final int SEAT_GIVE_UP=3;
    /** @param only null = lay the whole node; else just these (replacement) components next to the standing ones. */
    private static void place(ServerLevel l,CampaignSavedData d,CampaignNode n,Set<CampaignUnit> only){
        if(d.clock<n.seatRetryAt||!CampaignBudget.take())return; // heavy (site search, clearing, foundations): next round once this tick's budget is spent
        boolean partial=only!=null;
        // A player's base appeared here after the node was planned: move the node instead of waiting forever (it would keep firing invisibly).
        if(!partial&&CampaignTerrain.protectedArea(l,n.pos.x,n.pos.z)){n.diagnostic="player_site_conflict";CampaignRuntime.relocate(l,d,n,"player_site_conflict");return;}
        // Pass 1: real surface per component, chunk readiness and player blocks (never destroyed).
        LinkedHashMap<CampaignUnit,BlockPos> roots=new LinkedHashMap<>();
        // Pads that may not overlap: the ones chosen this round plus, for a replacement, the components still standing.
        LinkedHashMap<CampaignUnit,BlockPos> taken=new LinkedHashMap<>();
        if(partial)for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&u.alive()&&!only.contains(u)&&n.blocks.containsValue(u.id))taken.put(u,BlockPos.containing(u.pos));
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&u.alive()&&u.kind!=CampaignKind.ARMOR&&(!partial||only.contains(u))&&(partial||!CampaignVehicles.vehicle(u.kind))){
            BlockState state=state(u);if(state==null){n.diagnostic="missing_registered_component";return;}
            int radius=padRadius(u.kind);BlockPos col=BlockPos.containing(u.pos);
            for(int x=-radius;x<=radius+15;x+=16)for(int z=-radius;z<=radius+15;z+=16){BlockPos c=col.offset(Math.min(x,radius),0,Math.min(z,radius));
                if(!CampaignChunks.loaded(l,c)){com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l,u.id,new net.minecraft.world.level.ChunkPos(c),com.yourname.radaraddon.munition.terrain.LeasePurpose.PREPARATION,3);n.diagnostic="site_chunks_not_ready";return;}}
            // A lake or a house on the planned column no longer blocks the whole node (new worlds stayed on site_water, 10-19):
            // try columns around it, nearest ring first, without overlapping pads already chosen.
            BlockPos root=null;String first=null;int water=0,blocked=0,unloaded=0,crowded=0;
            for(int ring=0;ring<=SEAT_RINGS&&root==null;ring++)for(int dx=-ring;dx<=ring&&root==null;dx++)for(int dz=-ring;dz<=ring&&root==null;dz++){
                if(Math.max(Math.abs(dx),Math.abs(dz))!=ring)continue;BlockPos c=col.offset(dx*SEAT_STEP,0,dz*SEAT_STEP);
                if(!CampaignChunks.loaded(l,c.offset(-radius,0,-radius))||!CampaignChunks.loaded(l,c.offset(radius,0,radius))||!CampaignChunks.loaded(l,c.offset(-radius,0,radius))||!CampaignChunks.loaded(l,c.offset(radius,0,-radius))){unloaded++;continue;}
                BlockPos r=new BlockPos(c.getX(),ground(l,c.getX(),c.getZ()),c.getZ());
                if(overlaps(r,u.kind,taken)||NodeSites.nearPad(n,r.getX(),r.getZ(),radius+3)){crowded++;continue;}
                String bad=siteProblem(l,r,radius);if(bad==null)root=r;else{if(bad.equals("site_water"))water++;else{blocked++;if(first==null)first=bad;}}
            }
            if(root==null){
                // Every reason counted (the first rejection used to hide the rest), then retry; after SEAT_GIVE_UP rounds the whole node moves.
                n.diagnostic=u.kind+" 无处落位：水×"+water+" 障碍×"+blocked+(first==null?"":"("+first+")")+" 挤×"+crowded+" 未加载×"+unloaded+" · 第"+(n.seatFails+1)+"/"+SEAT_GIVE_UP+"轮";
                // A replacement that finds no pad just waits; it never moves the standing node. A lone vehicle tries another point.
                if(partial&&only.size()==1&&CampaignVehicles.vehicle(u.kind))CampaignVehicles.reroll(l,d,n,u);
                n.seatRetryAt=d.clock+SEAT_RETRY;if(!partial&&++n.seatFails>=SEAT_GIVE_UP)CampaignRuntime.relocate(l,d,n,"no_site");return;}
            roots.put(u,root);taken.put(u,root);
        }
        // Pass 2: clear vegetation/terrain above the pads, lay a stone-brick foundation under each 7x7 pad, re-seat the units.
        BlockState foundation=Blocks.STONE_BRICKS.defaultBlockState(),air=Blocks.AIR.defaultBlockState();
        // All clearing first, then all foundations: one pad's clearing must not undercut a neighbour's foundation.
        for(var e:roots.entrySet()){CampaignUnit u=e.getKey();BlockPos root=e.getValue();int radius=padRadius(u.kind);
            for(BlockPos p:BlockPos.betweenClosed(root.offset(-radius,0,-radius),root.offset(radius,9,radius)))if(!n.blocks.containsKey(p)&&!l.getBlockState(p).isAir()){CampaignScars.notePrior(l,n.id,p,l.getBlockState(p));l.setBlock(p,air,2);}}
        for(var e:roots.entrySet()){CampaignUnit u=e.getKey();BlockPos root=e.getValue();
            for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)for(int dy=1;dy<=FOUNDATION_DEPTH;dy++){BlockPos f=root.offset(x,-dy,z);if(l.getBlockState(f).isSolidRender(l,f))break;CampaignScars.notePrior(l,n.id,f,l.getBlockState(f));l.setBlock(f,foundation,2);CampaignScars.notePlaced(l,n.id,f,foundation);}
        }
        LinkedHashMap<BlockPos,BlockState> writes=new LinkedHashMap<>();LinkedHashMap<BlockPos,UUID> ownership=new LinkedHashMap<>();
        for(var e:roots.entrySet()){CampaignUnit u=e.getKey();BlockPos root=e.getValue();BlockState state=state(u);
            if(state.hasProperty(FleetLauncherBlock.FACING))state=state.setValue(FleetLauncherBlock.FACING,openFacing(l,root,preferredFacing(l,d,n,u))); // never aim the canisters into a hill
            writes.put(root,state);ownership.put(root,u.id);
            if(state.getBlock() instanceof FleetLauncherBlock)for(BlockPos off:FleetStructure.cells(state))ownership.put(root.offset(off),u.id);
        }
        // Units sit on their pads before the setBlock callbacks (CampaignBases.emitter matches by position); a failed write puts them back,
        // so a retry no longer drifts them ±20 blocks each time.
        Map<CampaignUnit,Vec3> olds=new HashMap<>();
        for(var e:roots.entrySet()){CampaignUnit u=e.getKey();BlockPos root=e.getValue();olds.put(u,u.pos);BlockPos old=BlockPos.containing(u.pos);
            if(!old.equals(root)){if(u.kind==CampaignKind.RADAR){RadiatingEmitterIndex.remove(l,old);EmitterWatch.invalidate(l,old);}u.pos=new Vec3(root.getX(),root.getY(),root.getZ());}}
        // Root ownership is installed before setBlock callbacks, so no normal radar controller takes over.
        for(BlockPos p:ownership.keySet())CampaignScars.notePrior(l,n.id,p,l.getBlockState(p)); // terrain repair (CampaignScars) puts these back when the node leaves
        n.blocks.putAll(ownership);n.placing=true;d.setDirty(); // the placing marker is reconciled by tick(); no forced save
        List<BlockPos> made=new ArrayList<>();
        for(var entry:writes.entrySet()){
            if(!l.setBlock(entry.getKey(),entry.getValue(),3)){n.diagnostic="placement_failed";rollback(l,d,n,made,olds,partial?ownership.keySet():null);return;}made.add(entry.getKey());
            if(entry.getValue().getBlock() instanceof FleetLauncherBlock&&!FleetStructure.fillCampaign(l,entry.getKey(),entry.getValue())){n.diagnostic="structure_failed";rollback(l,d,n,made,olds,partial?ownership.keySet():null);return;}
        }
        for(BlockPos p:ownership.keySet())CampaignScars.notePlaced(l,n.id,p,l.getBlockState(p));
        n.placing=false;n.placed=true;if(!partial)n.seatFails=0;n.diagnostic="";d.setDirty();
    }
    /** @param added null = whole-node placement (forget every block, count a failed round); else only these rows go. */
    private static void rollback(ServerLevel l,CampaignSavedData d,CampaignNode n,List<BlockPos> made,Map<CampaignUnit,Vec3> olds,Set<BlockPos> added){for(BlockPos p:made)l.removeBlock(p,false);
        if(added==null)n.blocks.clear();else n.blocks.keySet().removeAll(added);n.placing=false;
        olds.forEach((u,p)->{if(u.kind==CampaignKind.RADAR){RadiatingEmitterIndex.remove(l,BlockPos.containing(u.pos));EmitterWatch.invalidate(l,BlockPos.containing(u.pos));}u.pos=p;});
        n.seatRetryAt=d.clock+SEAT_RETRY;if(added==null&&++n.seatFails>=SEAT_GIVE_UP)CampaignRuntime.relocate(l,d,n,n.diagnostic);} // back off, then move the node
    private static BlockState state(CampaignUnit u){return switch(u.kind){
        case RADAR->com.yourname.radaraddon.array.ArrayContent.PATRIOT.defaultBlockState();
        case PAC2->FleetRegistry.LAUNCHERS.get(FleetLauncherKind.PATRIOT_PAC2).get().defaultBlockState().setValue(FleetLauncherBlock.FACING,Direction.SOUTH).setValue(FleetLauncherBlock.AMMO,u.ammo);
        case PAC3->FleetRegistry.LAUNCHERS.get(FleetLauncherKind.PATRIOT_PAC3_MSE).get().defaultBlockState().setValue(FleetLauncherBlock.FACING,Direction.SOUTH).setValue(FleetLauncherBlock.AMMO,u.ammo);
        case ASM->FleetRegistry.LAUNCHERS.get(FleetLauncherKind.ONIKS_TWIN).get().defaultBlockState().setValue(FleetLauncherBlock.FACING,Direction.SOUTH).setValue(FleetLauncherBlock.AMMO,Math.min(FleetLauncherKind.ONIKS_TWIN.cells,u.ammo));
        case COMMAND->Blocks.LODESTONE.defaultBlockState();case SUPPLY->Blocks.IRON_BLOCK.defaultBlockState();
        case ENGINEER->Blocks.SMITHING_TABLE.defaultBlockState();
        case CIWS->com.yourname.radaraddon.RadarAddonMod.AI_CIWS_BLOCK.get().defaultBlockState().setValue(com.yourname.radaraddon.block.AiCiwsBlock.FACING,Direction.SOUTH);
        case TOR->vehicle(com.yourname.radaraddon.RadarAddonMod.CAMPAIGN_TOR.get(),u);case GEPARD->vehicle(com.yourname.radaraddon.RadarAddonMod.CAMPAIGN_GEPARD.get(),u);case ARMOR,T72->null;case SMERCH->vehicle(com.yourname.radaraddon.RadarAddonMod.CAMPAIGN_SMERCH.get(),u);
        default->null;};}
    private static BlockState vehicle(net.minecraft.world.level.block.Block b,CampaignUnit u){return b.defaultBlockState().setValue(CampaignVehicleBlock.FACING,CampaignVehicles.facing(u)).setValue(CampaignVehicleBlock.WRECK,false);}
    public static void destroy(ServerLevel l,CampaignSavedData d,CampaignUnit u){CampaignNode n=d.nodes.get(u.node);if(n==null)return;
        if(n.blocks.containsValue(u.id))com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l,u.id,new net.minecraft.world.level.ChunkPos(BlockPos.containing(u.pos)),com.yourname.radaraddon.munition.terrain.LeasePurpose.EVENT,2);
        for(var row:new ArrayList<>(n.blocks.entrySet()))if(row.getValue().equals(u.id)&&CampaignChunks.loaded(l,row.getKey())){BlockPos root=BlockPos.containing(u.pos);BlockState expected=state(u);
            // Vehicles (10-21) leave their burning hulk: no longer a campaign block (unprotected), cleared when the replacement's pad is laid.
            if(CampaignVehicles.vehicle(u.kind)&&CampaignGroundTanks.usesLegacyWreck(u)&&row.getKey().equals(root)&&l.getBlockState(root).getBlock() instanceof CampaignVehicleBlock){l.setBlock(root,l.getBlockState(root).setValue(CampaignVehicleBlock.WRECK,true),3);if(l.getBlockEntity(root) instanceof CampaignVehicleBlockEntity be)be.markWreck(l);}
            else if((row.getKey().equals(root)&&expected!=null&&l.getBlockState(root).is(expected.getBlock()))||FleetStructure.owns(l,row.getKey(),root))l.removeBlock(row.getKey(),false);n.blocks.remove(row.getKey());}
        CampaignVehicles.forget(l,u);
        if(u.kind==CampaignKind.ARMOR)CampaignGroundTanks.died(l,d,u); // Also handles repeated cleanup after the hull is gone.
        if(u.kind==CampaignKind.RADAR){RadiatingEmitterIndex.remove(l,BlockPos.containing(u.pos));CampaignEmcon.forget(u.id);}
    }
}
