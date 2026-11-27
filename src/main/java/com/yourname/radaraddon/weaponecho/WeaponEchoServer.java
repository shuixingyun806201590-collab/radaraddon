package com.yourname.radaraddon.weaponecho;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.munition.MissileBurnout;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.munition.runtime.net.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.lang.ref.WeakReference;
import java.util.*;

/** Read-only presentation of entities outside native tracking, with bounded interest state. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class WeaponEchoServer {
    private static final Map<ServerLevel,WeaponEchoWorld> WORLDS=new IdentityHashMap<>();
    private static final Set<String> WARNED=new HashSet<>();
    private WeaponEchoServer(){}
    private static WeaponEchoWorld world(ServerLevel l){return WORLDS.computeIfAbsent(l,k->new WeaponEchoWorld());}
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent event){
        if(!(event.getLevel() instanceof ServerLevel l)||!VsPhysics.isLiveLevel(l))return;
        Entity e=event.getEntity();
        if(e instanceof Projectile && WeaponEchoTags.firstParty(e.getType())&&!WeaponEchoTags.covered(e.getType())
                && WARNED.add(e.getType().toShortString()))RadarAddonMod.LOGGER.warn("[HSE-VIS-2] unclassified projectile {}",e.getType());
        if(!WeaponEchoTags.visible(e)||MunitionRuntime.managed(e))return;
        var w=world(l);
        if(w.active.containsKey(e.getUUID()))return;
        if(w.active.size()>=WeaponEchoPolicy.MAX_ACTIVE){w.active.remove(w.active.keySet().iterator().next());w.overflow++;}
        w.active.put(e.getUUID(),new WeakReference<>(e));
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event){
        if(!(event.getLevel() instanceof ServerLevel l))return;
        var w=WORLDS.get(l);if(w==null)return;
        UUID id=event.getEntity().getUUID();var ref=w.active.get(id);
        if(ref!=null&&ref.get()==event.getEntity())w.active.remove(id);
        for(var a:w.audience.values()){a.nativeTracking.remove(id);a.stopped.remove(id);}
    }
    // FLY-1 corrected the original card's chunk-sent assumption. Track actual Forge entity
    // start/stop notifications, rather than infer entity tracking from terrain visibility.
    @SubscribeEvent public static void start(PlayerEvent.StartTracking event){
        if(!(event.getEntity() instanceof ServerPlayer player)||!(event.getTarget().level() instanceof ServerLevel l)
                ||!VsPhysics.isLiveLevel(l)||!WeaponEchoTags.visible(event.getTarget()))return;
        var a=world(l).audience.computeIfAbsent(player.getUUID(),k->new WeaponEchoAudience());
        a.nativeTracking.add(event.getTarget().getUUID());a.stopped.remove(event.getTarget().getUUID());
    }
    @SubscribeEvent public static void stop(PlayerEvent.StopTracking event){
        if(!(event.getEntity() instanceof ServerPlayer player)||!(event.getTarget().level() instanceof ServerLevel l))return;
        var w=WORLDS.get(l);if(w==null)return;var a=w.audience.get(player.getUUID());if(a==null)return;
        UUID id=event.getTarget().getUUID();if(a.nativeTracking.remove(id))a.stopped.put(id,l.getGameTime());
    }
    private static WeaponEchoRow sample(Entity e){
        Vec3 p=MunitionKinematics.worldPos(e),v=MunitionKinematics.worldDelta(e);
        double yaw=Math.toRadians(e.getYRot()),pitch=Math.toRadians(e.getXRot());
        Vec3 dir=MunitionKinematics.toWorldDir(e,new Vec3(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch)));
        float yr=(float)Math.toDegrees(Math.atan2(dir.x,dir.z)),xr=(float)Math.toDegrees(Math.atan2(dir.y,Math.hypot(dir.x,dir.z)));
        byte powered=(byte)((MissileBurnout.applies(e)||MissileBurnout.waterApplies(e))&&MissileBurnout.exhaustVisible(e)?1:0);
        return new WeaponEchoRow(e.getUUID(),BuiltInRegistries.ENTITY_TYPE.getId(e.getType()),p.x,p.y,p.z,(float)v.x,(float)v.y,(float)v.z,yr,xr,powered);
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel l)||!VsPhysics.isLiveLevel(l))return;
        var w=WORLDS.get(l);if(w==null)return;
        if(w.active.isEmpty()&&w.audience.isEmpty()){WORLDS.remove(l);return;}
        long now=l.getGameTime();
        w.samples.clear();
        for(var it=w.active.entrySet().iterator();it.hasNext();){
            var en=it.next();Entity e=en.getValue().get();
            if(e==null||!e.isAlive()||e.level()!=l||!e.isAddedToWorld()||MunitionRuntime.managed(e)||!WeaponEchoTags.visible(e)){it.remove();continue;}
            var row=sample(e);if(row.valid())w.samples.put(en.getKey(),row);
        }
        w.players.clear();
        for(ServerPlayer player:l.players()){
            UUID pid=player.getUUID();w.players.add(pid);
            var a=w.audience.computeIfAbsent(pid,k->new WeaponEchoAudience());
            a.stopped.entrySet().removeIf(en->now-en.getValue()>=WeaponEchoPolicy.TRACK_GRACE||!w.active.containsKey(en.getKey()));
            a.nativeTracking.retainAll(w.active.keySet());
            a.candidates.clear();a.wanted.clear();a.updates.clear();a.removals.clear();
            for(var en:w.active.entrySet()){
                UUID id=en.getKey();Entity e=en.getValue().get();WeaponEchoRow row=w.samples.get(id);
                if(e==null||row==null)continue;
                Long stopped=a.stopped.get(id);
                if(!WeaponEchoPolicy.wantsEcho(a.nativeTracking.contains(id),false,stopped==null?Long.MAX_VALUE:now-stopped))continue;
                boolean owner=e instanceof Projectile q&&q.getOwner()==player;
                double distance=player.distanceToSqr(row.x(),row.y(),row.z());
                int interval=MunitionSyncPolicy.interval(distance,owner);if(interval==0)continue;
                a.candidates.add(new WeaponEchoCandidate(e,row,distance,interval));
            }
            a.candidates.sort(Comparator.comparingDouble(WeaponEchoCandidate::distance));
            int cap=Math.min(WeaponEchoPolicy.MAX_BATCH,a.candidates.size());w.limited+=a.candidates.size()-cap;
            for(int i=0;i<cap;i++){
                var candidate=a.candidates.get(i);UUID id=candidate.row().id();a.wanted.add(id);
                Long old=a.lastSent.get(id);if(old==null||now-old>=candidate.interval()){a.updates.add(candidate.row());a.lastSent.put(id,now);}
            }
            for(var it=a.lastSent.entrySet().iterator();it.hasNext();){
                var en=it.next();if(a.wanted.contains(en.getKey()))continue;
                if(a.removals.size()>=WeaponEchoPolicy.MAX_BATCH)break;
                a.removals.add(en.getKey());it.remove();
            }
            if(!a.updates.isEmpty()||!a.removals.isEmpty())
                MunitionNetwork.sendEcho(player,new WeaponEchoPacket(l.dimension().location(),now,a.updates,a.removals));
        }
        w.audience.keySet().retainAll(w.players);
        if(w.active.isEmpty() && w.audience.values().stream().allMatch(a->a.lastSent.isEmpty()))WORLDS.remove(l);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){if(event.getLevel() instanceof ServerLevel l)WORLDS.remove(l);}
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){WORLDS.clear();WARNED.clear();}
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){for(var w:WORLDS.values())w.audience.remove(event.getEntity().getUUID());}
}
