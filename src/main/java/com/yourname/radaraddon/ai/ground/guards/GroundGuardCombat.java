package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.GroundState;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.ai.ground.gun.GiantArc;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** N90M/Z90M attack and installed-device assistance. Driving/goto remains owned by the existing ground driver. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundGuardCombat {
    private static final Map<ServerLevel, Map<Long, GroundGuardState>> WORLDS = new IdentityHashMap<>();
    private static final Map<ServerLevel, Set<Long>> REJECTED = new IdentityHashMap<>();
    private static final int SIGHT_CHECKS_PER_TICK = 8;
    private GroundGuardCombat() {}
    public static boolean supports(String model) { return GroundGuardRules.supports(model); }

    // Eight already-loaded terrain samples, once a second. A single isolated tree is not a ridge.
    private static boolean mountain(ServerLevel l,Vec3 center){
        int steep=0;
        for(int dx=-24;dx<=24;dx+=24)for(int dz=-24;dz<=24;dz+=24){
            if(dx==0 && dz==0)continue;
            int x=(int)Math.floor(center.x)+dx;
            int z=(int)Math.floor(center.z)+dz;
            var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null)continue;
            int y=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
            if(y<=l.getMinBuildHeight() || Math.abs(y+4-center.y)<9)continue;
            var block=chunk.getBlockState(new BlockPos(x,y,z));
            if(block.is(net.minecraft.tags.BlockTags.LOGS)||!block.getFluidState().isEmpty())continue;
            if(++steep>=2)return true;
        }
        return false;
    }
    public static boolean fixed(ServerLevel l,long ship){
        var s=get(l,ship);
        return s!=null && s.battery;
    }
    public static void pin(ServerLevel l,long ship,int ticks){
        var s=get(l,ship);
        if(s!=null && "n1000".equals(s.model))s.fixedUntil=Math.max(s.fixedUntil,l.getGameTime()+ticks);
    }
    public static void spotted(ServerLevel l,net.minecraft.world.entity.LivingEntity scout,long hull,java.util.UUID body){
        var units=WORLDS.get(l);
        if(units==null || !scout.isAlive() || hull<=0 && body==null)return;
        for(var s:units.values()){
            if(!"n1000".equals(s.model) || s.center==null || s.center.distanceToSqr(scout.position())>720*720
                    || !allied(s,scout))continue;
            var t=GroundIfvTargets.marked(l,s.shipId,s.center,GiantArc.REACH,hull,body);
            if(t==null || t.position().distanceToSqr(s.center)<180*180)continue;
            if(s.mark!=null && !s.mark.key().equals(t.key()) && validMark(s,s.mark))continue;
            s.spotter=scout.getUUID();s.mark=t;s.spotUntil=l.getGameTime()+140;
            pin(l,s.shipId,160);
        }
    }
    private static boolean allied(GroundGuardState s,net.minecraft.world.entity.LivingEntity scout){
        return com.yourname.radaraddon.ai.ground.ifv.GroundIff.entity(s.level,s.shipId,scout)
                ==com.yourname.radaraddon.ai.ground.ifv.GroundRelation.FRIENDLY;
    }
    private static boolean validMark(GroundGuardState s,GroundIfvTarget t){
        return s.battery && s.mark!=null && t!=null && s.mark.key().equals(t.key())
                && java.util.Objects.equals(t.owner(),s.mark.owner()) && s.level.getGameTime()<=s.spotUntil
                && s.level.getEntity(s.spotter) instanceof net.minecraft.world.entity.LivingEntity scout
                && scout.isAlive() && allied(s,scout) && s.mark.position().distanceToSqr(t.position())<16*16;
    }
    /** Never feed navigation a remembered contact or an inactive core. */
    public static boolean engaged(ServerLevel level, long shipId) {
        GroundGuardState state = get(level, shipId);
        return state != null && state.target != null && level.getGameTime() - state.lastTick <= 2;
    }

    public static boolean closeContact(ServerLevel level,long id) {
        var s=get(level,id);
        if(s==null || s.center==null || level.getGameTime()-s.lastTick>2)return false;
        return !s.indirect && s.target!=null && s.center.distanceToSqr(s.target.position())<=55*55
                || s.infantry!=null && s.center.distanceToSqr(s.infantry.position())<=55*55;
    }

    public static long approachTarget(ServerLevel level, long shipId) {
        GroundGuardState state = get(level, shipId);
        if (state == null || state.battery || !GroundGuardRules.cannon(state.model) || state.target == null
                || state.target.shipId() <= 0 || state.gun == null || state.gun.manual()) return 0;
        long age = level.getGameTime() - state.lastTick;
        return age >= 0 && age <= 2 ? state.target.shipId() : 0;
    }

    /** Leave driving to the order (including a stationary hold), independently of gunnery. */
    public static void yieldToOrder(ServerLevel level, long id) {
        GroundGuardState state = get(level, id);
        if (state != null) state.motion.routeAt = level.getGameTime();
    }

    /** Called only by an active automatic armour navigator. */
    public static double assaultLane(ServerLevel level, long id, long now, double fallback) {
        GroundGuardState state = get(level, id);
        if (state == null || state.battery) return fallback;
        state.motion.routeAt = now;
        return state.motion.net != null ? state.motion.wing : fallback;
    }

    public static boolean yieldDrive(ServerLevel level, long id, BlockPos pos, boolean manual) {
        GroundGuardState state = get(level, id);
        if (state == null || !state.core.getBlockPos().equals(pos))
            return ExistingBlockEntities.get(level,pos) instanceof GroundCoreBlockEntity core
                    && core.getPersistentData().getBoolean("GuardAttackDisabled");
        state.motion.manualDriver = manual;
        boolean release = manual || state.gun != null && state.gun.manual()
                || state.core.getPersistentData().getBoolean("GuardAttackDisabled");
        if (release) state.motion.cancel();
        return release;
    }

    public static GroundDriveIntent drive(ServerLevel level, long id, BlockPos pos, GroundState hull, GroundModel model, boolean debug) {
        GroundGuardState state = get(level, id);
        if (state == null || !state.core.getBlockPos().equals(pos) || state.core.isRemoved()) return null;
        if(state.battery && !debug && !state.motion.manualDriver)return GroundDriveIntent.STOP;
        return state.motion.drive(level.getGameTime(), hull, model, debug);
    }

    public static void obstructed(ServerLevel level, long id) {
        GroundGuardState state = get(level, id);
        if (state != null){state.motion.abort(level.getGameTime());pin(level,id,240);}
    }

    public static void coreTick(ServerLevel level, BlockPos pos, String model) {
        if (!supports(model) || !VsPhysics.isLiveLevel(level) || !level.getServer().isSameThread()) return;
        if (!(ExistingBlockEntities.get(level, pos) instanceof GroundCoreBlockEntity core)) return;
        Object ship = VsPhysics.shipAt(level, pos);
        long id = VsPhysics.shipId(ship);
        if (ship == null || id <= 0 || TaovAiBridge.pooled(id)) { coreRemoved(level, pos); return; }
        Set<Long> rejected = REJECTED.get(level);
        if (rejected != null && rejected.contains(id)) {
            core.setGuardCombatBlocked(true); coreRemoved(level, pos); return;
        }
        long now = level.getGameTime();
        Map<Long, GroundGuardState> units = WORLDS.computeIfAbsent(level, unused -> new HashMap<>());
        GroundGuardState state = units.get(id);
        if (state != null && state.core != core && !state.core.isRemoved()
                && ExistingBlockEntities.get(level, state.core.getBlockPos()) == state.core
                && now >= state.lastTick && now - state.lastTick <= 2) return; // one controller per hull
        if (state == null || state.core != core || !state.model.equals(model) || now < state.lastTick) {
            if (state != null) state.release("核心实例变化");
            state = new GroundGuardState(level, id, core, model, now);
            units.put(id, state);
        }
        if (state.lastTick == now) return;
        state.lastTick = now;
        state.center = VsPhysics.worldPos(ship);
        if (!finite(state.center) || state.sight == null || GroundTankSpawner.building(level, id)) {
            state.searchNow(now, "等待 TAOV 车体初始化"); return;
        }
        if("n1000".equals(model)){
            if((now+id)%20==0){
                Vec3 up=VsPhysics.directionToWorld(ship,new Vec3(0,1,0),false);
                if(up!=null && up.y<.978 || mountain(level,state.center))pin(level,id,200);
                var unit=com.yourname.radaraddon.campaign.CampaignRuntime.unit(level,id);
                if(com.yourname.radaraddon.campaign.CampaignSiegeTanks.siege(unit))pin(level,id,80);
            }
            boolean fixed=now<state.fixedUntil;
            if(fixed!=state.battery){
                state.battery=fixed;state.motion.cancel();state.searchNow(now,"切换阵地模式");
                RadarAddonMod.LOGGER.info("[N1000] ship={} mode={}",id,fixed?"BATTERY":"MOBILE");
            }
        }
        // APS stays active during targeting, reloads, explicit attack-off and manual gun control.
        state.devices.defend(level, now);
        var bounds = VsPhysics.worldBounds(ship);
        state.terrain.own(id, bounds);
        // A depressed barrel can be in the grass or behind the trench lip even when
        // the vehicle can see over it. Observation does not authorize the actual shot.
        state.look = state.center.add(0, bounds == null ? 1.5 :
                Math.max(0, bounds.maxY - state.center.y - .15), 0);
        if ((now + id) % 200 == 0 && ("n1000".equals(model) || core.getPersistentData().hasUUID("FrontSpawn"))) report(state);
        if (now - state.createdAt < GroundGuardRules.WARMUP_TICKS) { stop(state, now, "等待出生稳定"); return; }
        if ((state.gun == null || !state.gun.available()) && now >= state.nextFind) {
            if (state.gun != null) state.gun.release();
            state.nextFind = now + GroundGuardRules.DEVICE_SCAN_INTERVAL;
            state.gun = GroundGuardRules.cannon(model) ? GroundGuardCannon.find(level, id, core, model) : GroundGuardHeavyGun.find(level, id);
            state.searchNow(now, state.gun == null ? "等待原生主武器" : "主武器已连接");
        }
        boolean support = core.getPersistentData().hasUUID("SupportOwner");
        if (!com.yourname.radaraddon.campaign.FriendlyArmor.ready(level, id, core)) {
            stop(state, now, "友军归属或指挥员未就绪"); return;
        }
        if (core.getPersistentData().getBoolean("GuardAttackDisabled")) { stop(state, now, state.disabledMessage()); return; }
        var wheels = VsPhysics.wheelControllerIfPresent(ship);
        var drive = wheels == null ? null : wheels.groundDrive();
        if (drive != null && !drive.ai() && drive.fresh(now)) { stop(state, now, "玩家驾驶，攻击让权"); return; }
        if (state.gun != null && state.gun.manual()) { stop(state, now, "玩家操作主炮，攻击让权"); return; }
        Vec3 origin = state.gun == null ? state.center.add(0, 2, 0) : state.gun.muzzle();
        if (!finite(origin)) {
            if (state.gun != null) state.gun.idle();
            origin = state.gun == null ? state.center.add(0, 2, 0) : state.gun.muzzle();
        }
        if (!finite(origin)) {
            state.searchNow(now, "炮口坐标未就绪");
            updateDevices(state, now, support, false);
            return;
        }
        boolean giant="n1000".equals(model);
        boolean sensorLock=false;
        boolean locked = ordered(state, origin, now) || retaliate(state, origin, now);
        if(giant && state.target==null)locked=false;
        if (locked && state.target == null) {
            if (state.gun != null) state.gun.idle();
            updateDevices(state, now, support, false);
            return;
        }
        if(!locked && validMark(state,state.mark)){
            var fresh=GroundIfvTargets.refresh(level,id,state.center,mainReach(state),state.mark);
            if(validMark(state,fresh)){
                state.target=fresh;state.upper=false;locked=true;
            }
        }
        if(!locked && giant && state.indirect && state.target!=null){
            var t=state.target;
            if(N1000BatterySensor.eligible(level,t.shipId())){
                state.target=GroundIfvTargets.refresh(level,id,state.center,GiantArc.REACH,t);
                locked=sensorLock=state.target!=null;
            }else if(t.position().distanceToSqr(state.center)>384*384)state.searchNow(now,"远距特征已过期");
        }
        if (!locked && state.target != null) {
            GroundIfvTarget fresh = GroundIfvTargets.refresh(level, id, state.center, mainReach(state), state.target);
            if (fresh == null) state.searchNow(now, "目标资格变化，立即转移");
            else {
                state.target = observe(state, origin, fresh, state.upper);
                if (state.target == null) state.searchNow(now, "目标被遮挡，重新索敌");
                else state.upper = state.target != fresh;
            }
        }
        if (state.target == null && now >= state.nextScan) {
            acquire(state, origin, now);
        } else if (!locked && state.target != null && now >= state.nextReview) {
            acquire(state, origin, now);
        }
        if(giant && state.target==null && (now+id)%10==0){
            var remote=N1000BatterySensor.findLongRangeTarget(level,id,state.center,GiantArc.REACH);
            if(remote!=null && !state.review.skip(remote.key(),now,false)){
                state.target=remote;
                state.upper=false;
                sensorLock=true;
                state.gate.clear();
                state.review.resetAim();
            }
        }
        GroundIfvTarget wall=!locked && !giant && state.gun instanceof GroundGuardCannon
            ?state.link.select(state,support,now,mainReach(state)):null;
        GroundIfvTarget target = wall!=null?wall:state.target;
        if(wall!=null)state.upper=false;
        state.motion.contact(target, now);
        boolean acquired = target != null && state.gate.observe(now, target.key(), true, true);
        if (target != null && target.shipId() > 0 && GroundGuardRules.cannon(state.model))
            state.reserveArmorUntil = now + GroundGuardReview.CONTACT_MEMORY;
        state.indirect=giant && target!=null && (sensorLock || validMark(state,target)
                || target.position().distanceToSqr(state.center)>384*384
                || target.position().distanceToSqr(state.center)>220*220 && !clearTo(state,origin,target,state.upper));
        if(state.indirect){
            pin(level,id,160);
            if(!state.battery){state.battery=true;state.motion.cancel();}
        }
        if(state.gun instanceof GroundGuardCannon cannon)cannon.indirect(state.indirect);
        if (target != null && state.gun != null) state.gun.aim(target);
        updateDevices(state, now, support, acquired);
        if (target == null) {
            state.clear("搜索敌方目标");
            if (state.gun != null) state.gun.idle();
            return;
        }
        if (state.gun != null && !state.gun.hasSolution()) {
            state.aimBlocked++;
            if (giant && target.shipId() == 0 && state.gun instanceof GroundGuardCannon cannon && cannon.belowDepression()) {
                // Keep the contact for the roof guns without authorizing a shot from the main battery.
                state.review.resetAim();
                state.status = "目标在主炮俯角盲区（副武器接战）";
                return;
            }
            if (canCheckUpper(state, target)) state.upper = true;
            if (crest(state, target, origin, now, true)) return;
            failed(state, target, now, true, "主武器当前目标无可用射击解");
            return;
        }
        state.status = !acquired ? "确认并瞄准目标" : state.gun == null ? "主炮不可用，副武器交战" : state.gun.status();
        if (!acquired || state.gun == null) return;
        int ready = state.gun.readyBarrels();
        if (ready == 0) {
            if (state.gun.loading()) { state.review.resetAim(); return; }
            state.review.traversing(now, state.gun.aimError());
            failed(state, target, now, false, state.status);
            return;
        }
        // Revalidate the ownership feed immediately before the actual shot, then its curved native trajectory.
        GroundIfvTarget current = wall!=null?wall:GroundIfvTargets.refresh(level, id, state.center, mainReach(state), target);
        if (current != null && state.upper) current = upperPoint(state, current);
        int allowed = 0;
        boolean anyClear = false;
        for (int bits = ready; bits != 0; bits &= bits - 1) {
            int index = Integer.numberOfTrailingZeros(bits);
            Vec3[] path = state.gun.path(index);
            boolean sight = current != null && path != null && path.length >= 2
                    && (wall!=null || state.indirect || clearTo(state, path[0], current, state.upper));
            boolean clear = sight && pathClear(state, path, current.shipId(),wall);
            boolean lane = clear && friendlyClear(state,path,wall==null?current:null);
            anyClear |= clear;
            if (!clear) state.laneBlocked++;
            else if (!lane) state.friendlyBlocked++;
            if (state.gate.mayFire(now, target.key(), current != null, sight, lane, true)) allowed |= 1 << index;
        }
        if (allowed == 0) {
            if (!anyClear && current != null && crest(state, target, origin, now, false)) return;
            if (!anyClear && canCheckUpper(state, target)) state.upper = true;
            failed(state, target, now, true, !anyClear ? "炮口或弹道受阻" : "友军挡线"); return;
        }
        int fired = Integer.bitCount(state.gun.fireBarrels(wall==null?allowed:Integer.lowestOneBit(allowed)));
        if (fired != 0) {
            if(wall!=null)state.link.fired(now);
            if(giant)N1000BatterySensor.fired(level,id);
            if(state.indirect)RadarAddonMod.LOGGER.info("[N1000] indirect ship={} observer={} target={} range={} allowed={} realShots={}",
                    id,validMark(state,current)?state.spotter:"self",current.key(),Math.round(current.position().distanceTo(state.center)),allowed,fired);
            if (GroundIfvTargets.armorPriority(current) == 2) {
                state.armorShots += fired;
                state.lastArmor = current.shipId();
            }
            state.motion.fired(now);
            state.review.resetAim(); state.gate.fired(now); state.shots += fired; state.status = "主武器开火";
        } else failed(state, target, now, true, "主武器未能开火");
    }

    private static boolean crest(GroundGuardState state, GroundIfvTarget target, Vec3 muzzle, long now, boolean limited) {
        if (state.motion.blocked(now, target, muzzle, limited)) {
            state.review.resetAim();
            state.status = "炮口受阻，调整射位";
            return true;
        }
        return false;
    }

    private static boolean ordered(GroundGuardState state,Vec3 origin,long now){
        long id=com.yourname.radaraddon.campaign.FriendlyArmor.orderedShip(state.level,state.shipId);
        if(id<=0)return false;
        var candidate=GroundIfvTargets.attacker(state.level,state.shipId,id);
        if(candidate==null)return false;
        var fresh=GroundIfvTargets.refresh(state.level,state.shipId,state.center,mainReach(state),candidate);
        if(fresh==null)return false;
        var visible=observe(state,origin,fresh,state.upper);
        if(visible==null)return false;
        if(state.target==null || !visible.key().equals(state.target.key()))state.searchNow(now,"指挥指定目标");
        state.target=visible;state.upper=visible!=fresh;
        return true;
    }

    private static boolean retaliate(GroundGuardState state, Vec3 origin, long now) {
        var hit = com.yourname.radaraddon.ai.ground.GroundCrewHits.get(state.shipId);
        long source = hit == null ? 0 : hit.attacker(now);
        if (source > 0) {
            long until = now + hit.remaining(now);
            if (source != state.checkedAttacker || until != state.checkedUntil) {
                state.checkedAttacker = source;
                state.checkedUntil = until;
                if (state.focus != null && state.focus.shipId() == source) {
                    state.focusUntil = until; // repeated hits must not restart the firing gate
                } else {
                    var contact = GroundIfvTargets.attacker(state.level, state.shipId, source);
                    if (contact != null) {
                        state.focus = contact;
                        state.focusUntil = until;
                        if (state.target == null || !state.target.key().equals(contact.key()))
                            state.searchNow(now, "切换至来袭载具");
                    }
                }
            }
        }
        if (state.focus == null) return false;
        if (now >= state.focusUntil) {
            state.focus = null;
            state.searchNow(now, "反击结束，恢复载具优先");
            return false;
        }
        var fresh = GroundIfvTargets.refresh(state.level, state.shipId, state.center, mainReach(state), state.focus);
        if (fresh == null) {
            // Separate a range miss from a dead, newly friendly or recycled hull.
            var out = GroundIfvTargets.attacker(state.level, state.shipId, state.focus.shipId());
            if (out == null || !out.key().equals(state.focus.key()) || !java.util.Objects.equals(out.owner(), state.focus.owner())) {
                state.focus = null;
                state.searchNow(now, "攻击者失效，恢复索敌");
                return false;
            }
        }
        var visible = fresh == null ? null : observe(state, origin, fresh, state.upper);
        if (visible == null) {
            state.clear(fresh == null ? "攻击者超出射程，保留反击" : "攻击者被遮挡，保留反击");
        } else {
            state.target = visible;
            state.upper = visible != fresh;
        }
        return true;
    }

    private static void failed(GroundGuardState state, GroundIfvTarget target, long now, boolean obstructed, String why) {
        state.status = why;
        int reload = GroundGuardRules.cannon(state.model) ? GroundGuardRules.CANNON_RELOAD : GroundGuardRules.MACHINE_GUN_RELOAD;
        if (state.focus == null && state.review.failed(target.key(), now, obstructed, reload, GroundIfvTargets.armorPriority(target) > 0))
            state.searchNow(now, "短暂跳过无法命中的目标");
    }

    private static double mainReach(GroundGuardState state) {
        if("n1000".equals(state.model))return GiantArc.REACH;
        return GroundGuardRules.cannon(state.model)
                ? GroundIfvTargets.FRONT_ARMOR_REACH : GroundGuardRules.RANGE;
    }

    private static void acquire(GroundGuardState state, Vec3 origin, long now) {
        GroundIfvTarget current = state.target;
        double direct=Math.min(mainReach(state),GroundIfvTargets.FRONT_ARMOR_REACH);
        int count = current != null
                ? GroundIfvTargets.reviewHulls(state.level, state.shipId, state.center, direct, state.candidates)
                : GroundIfvTargets.gatherArmorFirst(state.level, state.shipId, state.center, direct, state.candidates);
        GroundIfvTarget best = null;
        boolean upper = false;
        int checked = 0, startTests = state.sightTests;
        boolean more = false;
        // Re-gather live identities in distance order each slice. Keep checked identities, not
        // list indices: a dead contact can compact the next list and hide its nearest successor.
        for (int i = 0; i < count; i++) {
            GroundIfvTarget candidate = state.candidates[i];
            if (candidate.shipId() == 0 && now < state.reserveArmorUntil) break;
            if (state.review.skip(candidate.key(), now, current != null && current.shipId() > 0)
                    || state.scanChecked.contains(candidate.key())) continue;
            if (current != null && !GroundGuardReview.upgrade(
                    GroundIfvTargets.armorPriority(candidate), GroundIfvTargets.armorPriority(current),
                    candidate.position().distanceToSqr(state.center), current.position().distanceToSqr(state.center))) break;
            // Four rays at most per hull (two observer positions by two points).
            // Keep the same total ray budget, continuing the pass on the next tick.
            int cost = canCheckUpper(state, candidate) ? 4 : 2;
            if (state.sightTests - startTests + cost > SIGHT_CHECKS_PER_TICK || current != null && checked >= 3
                    || state.scanChecked.size() >= GroundIfvTargets.MAX_CANDIDATES) {
                more = true; break;
            }
            state.scanChecked.add(candidate.key());
            checked++;
            best = observe(state, origin, candidate, false);
            if (best != null) { upper = best != candidate; break; }
        }
        // Use only the remaining observation budget for the platoon picture. Never count an unseen candidate.
        state.motion.sight(best, now);
        if (best != null || current != null) for (int i = 0; i < count && state.sightTests - startTests < SIGHT_CHECKS_PER_TICK; i++) {
            var c = state.candidates[i];
            if (!c.armored() || c == best || current != null && current.shipId() == c.shipId()) continue;
            if (clearTo(state, state.look, c, false)) state.motion.sight(c, now);
        }
        // A changing crowd must not grow the retained identities or the failed-pass budget.
        more = best == null && more && state.scanChecked.size() < GroundIfvTargets.MAX_CANDIDATES;
        if (!more) state.scanChecked.clear();
        state.nextScan = now + (more ? 1 : GroundGuardRules.SCAN_INTERVAL);
        Arrays.fill(state.candidates, null);
        // Resume the remaining higher-priority identities next tick, not the same
        // three blocked contacts on every review. A passing infantry target can
        // be preempted before its ten-tick acquisition gate opens.
        GroundIfvTarget retained = best != null ? best : current;
        state.nextReview = now + (more ? 1 : retained != null && retained.shipId() == 0 ? 5 : 16);
        if (best == null && current != null) return; // Keep uninterrupted aim and reload on routine review.
        state.target = best; state.upper = upper; if(best!=null)state.gate.clear(); state.review.resetAim();
    }

    private static boolean canCheckUpper(GroundGuardState state, GroundIfvTarget contact) {
        return GroundGuardRules.cannon(state.model) && GroundIfvTargets.armorPriority(contact) == 2;
    }

    private static GroundIfvTarget observe(GroundGuardState state, Vec3 muzzle, GroundIfvTarget contact, boolean high) {
        if("n1000".equals(state.model) && contact.position().distanceToSqr(state.center)>220*220
                && !clearTo(state,muzzle,contact,false)){
            if(contact.shipId()>0 && !N1000BatterySensor.eligible(state.level,contact.shipId())
                    && !validMark(state,contact) && (state.focus==null || !state.focus.key().equals(contact.key()))
                    && com.yourname.radaraddon.campaign.FriendlyArmor.orderedShip(state.level,state.shipId)!=contact.shipId())return null;
            return contact;
        }
        if (!canCheckUpper(state, contact))
            return visible(state, muzzle, contact.position()) || visible(state, state.look, contact.position()) ? contact : null;
        state.armorChecks++;
        if (!high && clearTo(state, muzzle, contact, false)) return contact;
        // The world box can contain air around the turret. Only accept the
        // raised point when this exact ship's loaded voxels were hit.
        GroundIfvTarget raised = upperPoint(state, contact);
        if (raised != null && clearTo(state, muzzle, raised, true)) return raised;
        if (high && clearTo(state, muzzle, contact, false)) return contact;
        if (clearTo(state, state.look, contact, false)) return contact;
        if (raised != null && clearTo(state, state.look, raised, true)) return raised;
        state.armorMasked++;
        return null;
    }

    private static GroundIfvTarget upperPoint(GroundGuardState state, GroundIfvTarget contact) {
        Object ship = VsPhysics.loadedShipById(state.level, contact.shipId());
        var box = ship == null ? null : VsPhysics.worldBounds(ship);
        if (box == null) return null;
        Vec3 point = contact.position().add(0, Math.max(0, box.maxY - contact.position().y - .45), 0);
        if (!box.contains(point)) return null;
        return new GroundIfvTarget(contact.key(), contact.owner(), contact.shipId(), contact.entityUuid(),
                contact.providerId(), contact.providerKey(), point, contact.velocity(), contact.radius(), contact.armored());
    }

    private static boolean clearTo(GroundGuardState state, Vec3 from, GroundIfvTarget target, boolean requireHull) {
        if (!visible(state, from, target.position())) return false;
        long hit = state.terrain.hitHull();
        return hit == target.shipId() || hit == 0 && !requireHull;
    }

    private static void report(GroundGuardState state) {
        GroundIfvTarget target = state.target;
        RadarAddonMod.LOGGER.info("[FrontArmor] ship={} target={} range={} upper={} state={} shots={} armorShots={} lastArmor={} "
                        + "armorChecks={} masked={} aimBlocked={} pathBlocked={} friendlyBlocked={} {}",
                state.shipId, target == null ? "none" : target.shipId() > 0 ? target.shipId() : "person",
                target == null ? -1 : Math.round(target.position().distanceTo(state.center)), state.upper,
                state.status, state.shots, state.armorShots, state.lastArmor, state.armorChecks, state.armorMasked, state.aimBlocked,
                state.laneBlocked, state.friendlyBlocked, state.gun instanceof GroundGuardCannon c ? c.diagnostic() : "");
        state.armorChecks = state.armorMasked = state.aimBlocked = state.laneBlocked = state.friendlyBlocked = 0;
    }

    private static void updateDevices(GroundGuardState state, long now, boolean support, boolean acquired) {
        GroundIfvTarget target = infantry(state, now);
        // A separate NPC contact survives a main-target change. Devices still validate visibility,
        // identity and the full friendly path before every action.
        state.infantry = target;
        state.devices.attack(state.level, now, state.center, target != null ? target : state.target,
                target != null || acquired);
    }

    private static GroundIfvTarget infantry(GroundGuardState state, long now) {
        Vec3 eye = state.center.add(0, 2, 0);
        if (state.infantry != null) {
            GroundIfvTarget current = GroundIfvTargets.refresh(state.level, state.shipId, state.center,
                    GroundGuardRules.RANGE, state.infantry);
            if (current != null && visible(state, eye, current.position())) return current;
        }
        if (state.target != null && state.target.shipId()==0 && visible(state, eye, state.target.position())) return state.target;
        if (now < state.nextInfantryScan) return null;
        state.nextInfantryScan = now + GroundGuardRules.SCAN_INTERVAL;
        int count = GroundIfvTargets.gatherNearest(state.level, state.shipId, state.center,
                GroundGuardRules.RANGE, state.candidates);
        int checked = 0;
        GroundIfvTarget found = null;
        for (int i = 0; i < count && checked < SIGHT_CHECKS_PER_TICK; i++) {
            state.infantryCursor %= count;
            GroundIfvTarget candidate = state.candidates[state.infantryCursor++];
            if (candidate.shipId()!=0) continue;
            checked++;
            if (visible(state, eye, candidate.position())) { found = candidate; break; }
        }
        Arrays.fill(state.candidates, null);
        return found;
    }

    private static void stop(GroundGuardState state, long now, String why) {
        state.motion.cancel();
        state.searchNow(now, why);
        state.infantry = null;
        state.nextInfantryScan = now;
        state.infantryCursor = 0;
        if (state.gun != null) state.gun.idle();
        state.devices.attack(state.level, now, state.center, null, false);
    }
    private static boolean visible(GroundGuardState state, Vec3 from, Vec3 to) {
        state.sightTests++;
        return finite(from) && finite(to) && state.sight.rayClear(from.x, from.y, from.z, to.x, to.y, to.z);
    }
    private static boolean friendlyClear(GroundGuardState s,Vec3[] path,GroundIfvTarget target){
        if(!s.indirect)return !GroundIfvTargets.friendlyInPath(s.level,s.shipId,path,target);
        int start=0;
        double length=0;
        for(int i=1;i<path.length;i++){
            double segment=path[i].distanceTo(path[i-1]);
            if(length+segment>900){
                if(GroundIfvTargets.friendlyInPath(s.level,s.shipId,Arrays.copyOfRange(path,start,i),target))return false;
                start=i-1;
                length=0;
            }
            length+=segment;
        }
        return !GroundIfvTargets.friendlyInPath(s.level,s.shipId,Arrays.copyOfRange(path,start,path.length),target);
    }

    private static boolean pathClear(GroundGuardState state, Vec3[] path, long targetShip,GroundIfvTarget wall) {
        if (path == null || path.length < 2 || path.length > GroundIfvTargets.MAX_PATH_POINTS) return false;
        double left=state.indirect?16:Double.POSITIVE_INFINITY;
        for (int i = 1; i < path.length; i++) {
            Vec3 a = path[i - 1], b = path[i];
            if(!finite(a) || !finite(b))return false;
            double length=a.distanceTo(b);
            if(wall!=null){
                double gap=a.distanceTo(wall.position());
                if(gap<=1.25)return true;
                if(b.distanceToSqr(wall.position())<=1.25*1.25)left=Math.min(left,gap-1.25);
            }
            if(length>left)b=a.lerp(b,left/length);
            left-=length;
            state.sightTests++;
            if (state.sight.screened(a.x, a.y, a.z, b.x, b.y, b.z)
                    || !state.terrain.rayClear(a.x, a.y, a.z, b.x, b.y, b.z, targetShip)) return false;
            long hit = state.terrain.hitHull();
            if (hit != 0) return hit == targetShip;
            if(left<=0)return true;
        }
        return true;
    }
    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z)
                && Math.abs(p.x) < 27_000_000 && Math.abs(p.z) < 27_000_000;
    }

    public static void coreRemoved(Level level, BlockPos core) {
        Map<Long, GroundGuardState> units = WORLDS.get(level);
        if (units == null) return;
        for (Iterator<GroundGuardState> it = units.values().iterator(); it.hasNext();) {
            GroundGuardState state = it.next();
            if (state.core.getBlockPos().equals(core)) { state.release("核心卸载或移除"); it.remove(); }
        }
        if (units.isEmpty()) WORLDS.remove(level);
    }

    public static void buildFinished(ServerLevel level, long shipId, BlockPos pos, boolean success) {
        if (!VsPhysics.isLiveLevel(level) || shipId <= 0) return;
        if (success) {
            Set<Long> rejected = REJECTED.get(level);
            if (rejected != null) { rejected.remove(shipId); if (rejected.isEmpty()) REJECTED.remove(level); }
        } else REJECTED.computeIfAbsent(level, unused -> new HashSet<>()).add(shipId);
        Object ship = VsPhysics.loadedShipById(level, shipId);
        if (ship != null && VsPhysics.shipLevel(level, ship) instanceof ServerLevel yard) {
            CrewShipScan.forEach(yard, ship, be -> {
                if (be instanceof GroundCoreBlockEntity core) core.setGuardCombatBlocked(!success);
            });
        } else if (pos != null && ExistingBlockEntities.get(level, pos) instanceof GroundCoreBlockEntity core)
            core.setGuardCombatBlocked(!success);
        GroundGuardState state = get(level, shipId);
        if (state != null) state.searchNow(level.getGameTime(), success ? "车体生成完成" : "生成失败，持久停火");
    }

    public static void forget(long shipId) {
        for (Map<Long, GroundGuardState> units : WORLDS.values()) {
            GroundGuardState state = units.remove(shipId);
            if (state != null) state.release("TAOV船体回池");
        }
        for (Set<Long> rejected : REJECTED.values()) rejected.remove(shipId);
    }
    public static int apsRemaining(ServerLevel level, long shipId) {
        GroundGuardState state = get(level, shipId); return state == null ? -1 : GroundGuardRules.hasAps(state.model) ? state.devices.apsRemaining() : 0;
    }
    public static void capApsRemaining(ServerLevel level, long shipId, int remaining) {
        GroundGuardState state = get(level, shipId); if (state != null) state.devices.capApsRemaining(remaining);
    }
    public static void apsRoundSpent(ServerLevel level, long shipId, com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity launcher) {
        GroundGuardState state = get(level, shipId);
        if (state != null) state.devices.apsRoundSpent(level, launcher);
    }
    public static String status(ServerLevel level, long shipId) {
        GroundGuardState state = get(level, shipId); return state == null ? "地面载具攻击系统未连接" : state.describe();
    }
    public static boolean hasCore(ServerLevel level, long shipId) {
        var state = get(level, shipId);
        return state != null && !state.core.isRemoved() && state.lastTick >= level.getGameTime() - 2
                && state.lastTick <= level.getGameTime();
    }
    public static String model(ServerLevel level, long shipId) {
        GroundGuardState state = get(level, shipId); return state == null ? "" : state.model;
    }
    public static boolean setAttackEnabled(ServerLevel level, long shipId, boolean enabled) {
        GroundGuardState state = get(level, shipId);
        if (state == null) return false;
        state.core.getPersistentData().putBoolean("GuardAttackDisabled", !enabled);
        state.core.setChanged();
        state.searchNow(level.getGameTime(), enabled ? "攻击开启" : state.disabledMessage());
        if (!enabled) state.motion.cancel();
        if (!enabled && state.gun != null) state.gun.release();
        return true;
    }
    private static GroundGuardState get(ServerLevel level, long shipId) {
        Map<Long, GroundGuardState> units = WORLDS.get(level); return units == null ? null : units.get(shipId);
    }
    public static void clearAll() {
        for (Map<Long, GroundGuardState> units : WORLDS.values()) for (GroundGuardState state : units.values()) state.release("服务器停止");
        WORLDS.clear(); REJECTED.clear();
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        for (Iterator<Map.Entry<ServerLevel, Map<Long, GroundGuardState>>> worlds = WORLDS.entrySet().iterator(); worlds.hasNext();) {
            var world = worlds.next(); long now = world.getKey().getGameTime();
            world.getValue().values().removeIf(state -> {
                if (now >= state.lastTick && now - state.lastTick <= 2) return false;
                state.release("核心心跳丢失"); return true;
            });
            if (world.getValue().isEmpty()) worlds.remove();
            else if (now % 5 == 0) GroundGuardPlatoon.schedule(world.getValue(), now);
        }
    }
    @SubscribeEvent public static void unloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            Map<Long, GroundGuardState> units = WORLDS.remove(level);
            if (units != null) for (GroundGuardState state : units.values()) state.release("世界卸载");
            REJECTED.remove(level);
        }
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { clearAll(); }
}
