package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontPressure;
import com.yourname.radaraddon.campaign.front.FrontRoster;
import com.yourname.radaraddon.campaign.front.FrontSector;
import com.yourname.radaraddon.campaign.soldier.FrontPlatoon;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.yourname.radaraddon.campaign.DailyMissionActors.*;

/** Uses front-line squad ownership so these temporary soldiers cannot join a town's reinforcements. */
final class DailyPlatoon {
    private final Map<UUID,Integer> slots = new HashMap<>();
    private final FrontPlatoon troops;
    private final UUID owner;
    private final BitSet accidents = new BitSet(FrontSector.SLOTS);
    private long last = Long.MIN_VALUE;
    private int spawned;

    DailyPlatoon(UUID mission, UUID owner) {
        this.owner = owner;
        long seed = mission.getMostSignificantBits() ^ mission.getLeastSignificantBits();
        troops = new FrontPlatoon(false, seed, new FrontPressure(seed), new FrontRoster());
    }

    DailyActorStatus update(ServerLevel level, UUID record, Vec3 spawn, Vec3 goal, CompoundTag memory, boolean canSpawn) {
        long now = level.getGameTime();
        if (now != last) {
            // FrontPlatoon drops dead references during update. Classify the whole batch first.
            if (troops.roster.depleted()) for (int i = 0; i < FrontSector.SLOTS; i++) {
                var fallen = troops.at(i);
                if (fallen == null || !troops.roster.replacement(i) || fallen.isAlive()) continue;
                var source = fallen.getLastDamageSource();
                if (source != null && source.getEntity() == null && source.getDirectEntity() == null
                        && (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING)
                        || source.is(DamageTypes.DROWN) || source.is(DamageTypes.FALL)
                        || source.is(DamageTypes.FELL_OUT_OF_WORLD))
                        && !nearby(level, owner, fallen.position(), 1000)) accidents.set(i);
            }
            troops.update(now, now, FrontSector.SLOTS);
            last = now;
            spawned = 0;
        }
        int slot = slots.getOrDefault(record, -1);
        if (slot < 0) {
            for (int i = 0; i < FrontSector.SLOTS; i++) {
                if (slots.containsValue(i)) continue;
                slots.put(record, slot = i);
                troops.roster.joined(slot, now);
                break;
            }
        }
        if (slot < 0) return status(memory, spawn, "PENDING");
        // A casualty is an explicit roster transition. Removal on chunk unload or world save is not a kill.
        if (troops.roster.replacement(slot)) return status(memory, spawn, accidents.get(slot) ? "LOST" : "DESTROYED");
        var soldier = troops.at(slot);
        if (soldier != null && soldier.isAlive())
            return new DailyActorStatus(soldier.position(), 0, soldier.getHealth() / soldier.getMaxHealth(), "SPAWNED");

        String state = memory.hasUUID("entityUuid") ? "UNLOADED_ALIVE" : "PENDING";
        if (!canSpawn || spawned >= 3 || memory.getLong("retry") > now) return status(memory, spawn, state);
        Vec3 origin = position(memory, spawn);
        if (!ready(level, record, origin)) return status(memory, spawn, state);
        int start = memory.getInt("search");
        for (int i = start; i < start + 5; i++) {
            Vec3 at = DailyPlacement.candidate(origin, i % 48, 22);
            var floor = CityPatrolPads.column(level, at);
            if (floor == null) continue;
            var feet = floor.above();
            var box = new AABB(feet).expandTowards(0, 1, 0);
            if (!level.noCollision(box) || VsPhysics.loadedShipsIn(level, box, new long[1], 0) != 0
                    || !level.getEntitiesOfClass(LivingEntity.class, box).isEmpty()) continue;
            float yaw = (float) Math.toDegrees(Math.atan2(at.x - goal.x, goal.z - at.z));
            float hp = memory.contains("health") ? memory.getFloat("health") : 1;
            troops.roster.watch.health(slot, hp * 20);
            if (!troops.spawn(level, slot, feet, feet, yaw, List.of())) continue;
            spawned++;
            soldier = troops.at(slot);
            soldier.setHealth(soldier.getMaxHealth() * hp);
            memory.putUUID("entityUuid", soldier.getUUID());
            memory.remove("search");
            return new DailyActorStatus(soldier.position(), 0, hp, "SPAWNED");
        }
        memory.putInt("search", start + 5);
        if (start % 48 + 5 >= 48) retry(level, record, memory, "infantry pad");
        return status(memory, spawn, state);
    }

    void retire(UUID record) {
        Integer slot = slots.remove(record);
        if (slot == null) return;
        accidents.clear(slot);
        var soldier = troops.at(slot);
        if (soldier != null && soldier.isAlive()) soldier.discard();
    }

    void close() {
        troops.close();
    }
}
