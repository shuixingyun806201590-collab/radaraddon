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
        if(w.byId.containsKey(e.getUUID()))return;
        if(w.active.size()>=WeaponEchoPolicy.MAX_ACTIVE){w.remove(0);w.overflow++;}
        var entry = new WeaponEchoCandidate(e);
        w.byId.put(entry.id, entry);
        w.active.add(entry);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event){
        if(!(event.getLevel() instanceof ServerLevel l))return;
        var w=WORLDS.get(l);if(w==null)return;
        UUID id=event.getEntity().getUUID();var ref=w.byId.get(id);
        if(ref!=null && ref.get()==event.getEntity()) w.remove(w.active.indexOf(ref));
    }
    // FLY-1 corrected the original card's chunk-sent assumption. Track actual Forge entity
    // start/stop notifications, rather than infer entity tracking from terrain visibility.
    @SubscribeEvent public static void start(PlayerEvent.StartTracking event){
        if(!(event.getEntity() instanceof ServerPlayer player)||!(event.getTarget().level() instanceof ServerLevel l)
                ||!VsPhysics.isLiveLevel(l)||!WeaponEchoTags.visible(event.getTarget()))return;
        var a=world(l).audience.computeIfAbsent(player.getUUID(),k->new WeaponEchoAudience());
        a.nativeTracking.add(event.getTarget().getUUID());
    }
    @SubscribeEvent public static void stop(PlayerEvent.StopTracking event){
        if(!(event.getEntity() instanceof ServerPlayer player)||!(event.getTarget().level() instanceof ServerLevel l))return;
        var w=WORLDS.get(l);if(w==null)return;var a=w.audience.get(player.getUUID());if(a==null)return;
        a.nativeTracking.remove(event.getTarget().getUUID());
    }
    private static WeaponEchoRow sample(Entity e, Vec3 p){
        Vec3 v=MunitionKinematics.worldDelta(e);
        double yaw=Math.toRadians(e.getYRot()),pitch=Math.toRadians(e.getXRot());
        Vec3 dir=MunitionKinematics.toWorldDir(e,new Vec3(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch)));
        float yr=(float)Math.toDegrees(Math.atan2(dir.x,dir.z)),xr=(float)Math.toDegrees(Math.atan2(dir.y,Math.hypot(dir.x,dir.z)));
        byte powered=(byte)((MissileBurnout.applies(e)||MissileBurnout.waterApplies(e))&&MissileBurnout.exhaustVisible(e)?1:0);
        return new WeaponEchoRow(e.getUUID(),BuiltInRegistries.ENTITY_TYPE.getId(e.getType()),p.x,p.y,p.z,(float)v.x,(float)v.y,(float)v.z,yr,xr,powered);
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel l)||!VsPhysics.isLiveLevel(l))return;
        var w=WORLDS.get(l);if(w==null)return;
        long now = l.getGameTime();
        for (int i = w.active.size() - 1; i >= 0; i--) {
            Entity e = w.active.get(i).get();
            if (e == null || !e.isAlive() || e.level() != l || !e.isAddedToWorld()
                    || MunitionRuntime.managed(e) || !WeaponEchoTags.visible(e)) w.remove(i);
        }
        var players = l.players();
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer player = players.get(i);
            var a = w.audience.get(player.getUUID());
            if (a == null) {
                if (w.active.isEmpty()) continue;
                a = new WeaponEchoAudience();
                w.audience.put(player.getUUID(), a);
            }
            sync(l, w, a, player, now);
        }
        if (w.active.isEmpty()) WORLDS.remove(l);
    }

    private static void sync(ServerLevel level, WeaponEchoWorld world, WeaponEchoAudience a,
                             ServerPlayer player, long now) {
        for (int i = 0; i < world.active.size(); i++) {
            var entry = world.active.get(i);
            if (!WeaponEchoPolicy.wantsEcho(a.nativeTracking.contains(entry.id), false)) continue;
            Entity entity = entry.get();
            if (entity == null) continue;
            Vec3 position = entry.worldPosition(entity, now);
            double distance = player.distanceToSqr(position.x, position.y, position.z);
            boolean owner = entity instanceof Projectile q && q.getOwner() == player;
            int interval = MunitionSyncPolicy.interval(distance, owner);
            if (interval != 0 && !a.offer(entry, distance, interval)) world.limited++;
        }
        for (int i = a.known.size() - 1; i >= 0; i--) {
            UUID id = a.known.get(i);
            if (!a.selected(id)) {
                a.known.remove(i);
                a.lastSent.removeLong(id);
                a.removals.add(id);
            }
        }
        for (int i = 0; i < a.size; i++) {
            var entry = a.nearest[i];
            boolean known = a.lastSent.containsKey(entry.id);
            if (known && now - a.lastSent.getLong(entry.id) < a.intervals[i]) continue;
            Entity entity = entry.get();
            if (entity == null) continue;
            if (entry.sampleTick != now) {
                entry.row = sample(entity, entry.worldPosition(entity, now));
                entry.sampleTick = now;
            }
            if (!entry.row.valid()) continue;
            if (!known) a.known.add(entry.id);
            a.updates.add(entry.row);
            a.lastSent.put(entry.id, now);
        }
        if (!a.updates.isEmpty() || !a.removals.isEmpty())
            MunitionNetwork.sendEcho(player, new WeaponEchoPacket(level.dimension().location(), now, a.updates, a.removals));
        a.reset();
    }

    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerLevel previous = player.server.getLevel(event.getFrom());
            var w = WORLDS.get(previous);
            if (w != null) w.audience.remove(player.getUUID());
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){if(event.getLevel() instanceof ServerLevel l)WORLDS.remove(l);}
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){WORLDS.clear();WARNED.clear();}
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){for(var w:WORLDS.values())w.audience.remove(event.getEntity().getUUID());}
}
