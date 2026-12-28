package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.LogisticsRoster;
import com.yourname.radaraddon.campaign.RegionOrders;
import com.yourname.radaraddon.logistics.RadioInfantry;
import com.yourname.radaraddon.logistics.SeaLanding;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** FOB soldiers stay in the existing radio/remote combat ledger. A live soldier has
 * no independent chunk save. Each autosave projects live members into that ledger. */
public final class LogisticsRosterFoot {
    static final String LEASE = "FobDeployment";
    static final String RETURNING = "FobRecall";
    private final List<CompoundTag> rows;
    private ServerLevel world;

    LogisticsRosterFoot(List<CompoundTag> rows) { this.rows = rows; }

    private static CompoundTag row(UUID owner, UUID lease, int squad, Vec3 at) {
        var row = new CompoundTag();
        row.putUUID("owner", owner);
        row.putUUID(LEASE, lease);
        row.putInt("id", squad);
        row.putInt("town", -1);
        LogisticsRoster.position(row, at);
        row.put("people", new ListTag());
        return row;
    }

    private static CompoundTag find(List<CompoundTag> list, UUID lease) {
        for (var row : list) if (row.hasUUID(LEASE) && row.getUUID(LEASE).equals(lease)) return row;
        return null;
    }

    private static void destination(CompoundTag row, Vec3 point, boolean returning) {
        if (point == null) return;
        row.putDouble("gx", point.x);
        row.putDouble("gz", point.z);
        row.putBoolean(RETURNING, returning);
        row.remove("radio76");
    }

    private static void add(List<CompoundTag> list, FriendlySoldier soldier) {
        if (soldier.logistics == null || soldier.squad < 0 || soldier.owner == null || soldier.getHealth() <= 0) return;
        var saved = find(list, soldier.logistics);
        if (saved == null) {
            saved = row(soldier.owner, soldier.logistics, soldier.squad, soldier.position());
            if (soldier.squadData != null) saved.putDouble("pressure", soldier.squadData.mind.stress.pressure());
            destination(saved, soldier.logisticsGoal, soldier.logisticsRecall);
            list.add(saved);
        }
        ListTag people = saved.getList("people", 10);
        for (int i=0; i<people.size(); i++)
            if (people.getCompound(i).hasUUID("UUID") && soldier.getUUID().equals(people.getCompound(i).getUUID("UUID"))) return;
        var tag = RemoteSquads.member(soldier, soldier.member);
        tag.putDouble("dx92", soldier.getX() - saved.getDouble("x"));
        tag.putDouble("dz92", soldier.getZ() - saved.getDouble("z"));
        people.add(tag);
    }

    void unloaded(ServerLevel level, FriendlySoldier soldier) {
        add(rows, soldier);
        RegionOrders.remoteDirty(level);
    }

    void write(ListTag out) {
        if (world == null) return;
        var active = new ArrayList<CompoundTag>();
        for (var tag : out) if (tag instanceof CompoundTag row && row.hasUUID(LEASE)) active.add(row);
        int existing = active.size();
        for (var soldier : FriendGroup.all(world)) if (soldier.isAlive()) add(active, soldier);
        for (int i=existing; i<active.size(); i++) out.add(active.get(i));
    }

    void waking(ServerLevel level, CompoundTag row, FriendlySoldier soldier) {
        world = level;
        soldier.logistics = row.getUUID(LEASE);
        soldier.logisticsRecall = row.getBoolean(RETURNING);
        if (row.contains("gx")) soldier.logisticsGoal = new Vec3(row.getDouble("gx"), soldier.getY(), row.getDouble("gz"));
    }

    private static ListTag fresh(ServerLevel level, UUID owner, Vec3 from, int lot) {
        var template = SquadTemplate.common(lot);
        int[] roles = template.roster(0);
        var members = new ListTag();
        for (int i=0; i<roles.length; i++) {
            FriendlySoldier actor = SoldierContent.FRIENDLY.create(level);
            if (actor == null) return new ListTag();
            actor.owner = owner;
            actor.setKind(roles[i]);
            actor.equip(template, i);
            actor.dress(i, false, false);
            actor.moveTo(from.x, from.y, from.z, 0, 0);
            members.add(RemoteSquads.member(actor, i));
        }
        return members;
    }

    public boolean start(ServerLevel level, CompoundTag state, Vec3 from, Vec3 target) {
        if (SoldierContent.FRIENDLY == null || RegionOrders.remoteGroups(level).full()) return false;
        var lease = state.getUUID("lease");
        var owner = state.getUUID("owner");
        var members = state.contains("resting") ? state.getList("resting", 10).copy() : fresh(level, owner, from, state.getInt("squadLot"));
        if (members.isEmpty() || members.size() > FriendRules.SQUAD || find(rows, lease) != null) return false;
        var unique = new HashSet<UUID>();
        for (int i=0; i<members.size(); i++) {
            var person = members.getCompound(i);
            person.putInt("index74",i);
            person.putDouble("dx92",SquadLayout.lateral(i));
            person.putDouble("dz92",SquadLayout.forward(i));
            person.remove(FriendlySoldier.HOLD);
            person.remove(FriendlySoldier.HOLD_YAW);
            if (!person.hasUUID("UUID") || !unique.add(person.getUUID("UUID")) || level.getEntity(person.getUUID("UUID")) != null
                    || !person.hasUUID(FriendlySoldier.OWNER) || !owner.equals(person.getUUID(FriendlySoldier.OWNER))) return false;
        }
        var squad = FriendRules.nextSquadId();
        var saved = row(owner, lease, squad, from);
        saved.put("people", members);
        destination(saved, target, false);
        world = level;
        rows.add(saved);
        state.putInt("squad", squad);
        state.remove("resting");
        RegionOrders.remoteDirty(level);
        return true;
    }

    private static boolean close(Vec3 at, Vec3 target) {
        return target != null && Math.hypot(at.x - target.x, at.z - target.z) <= 6;
    }

    /** A partially unloaded squad still occupies one slot. Never recall its live half
     * without the unloaded half, or a transport manifest still in flight. */
    public String tick(ServerLevel level, CompoundTag state, Vec3 target) {
        return inspect(level,state,target,false);
    }

    // A forced recall may waive travel distance only. It cannot pull a passenger, a contested
    // transport manifest, a wounded-in-combat soldier, a pending grenade or a different lease.
    private String inspect(ServerLevel level, CompoundTag state, Vec3 target, boolean force) {
        var lease = state.getUUID("lease");
        var owner = state.getUUID("owner");
        int squad = state.getInt("squad");
        var saved = find(rows, lease);
        boolean recall = state.getBoolean("recall");
        boolean arrived = target != null;
        boolean damaged = false;
        int count = 0;
        Vec3 total = Vec3.ZERO;
        if (saved != null) {
            if (!owner.equals(saved.getUUID("owner")) || saved.getInt("id") != squad) return "LOST";
            var members = saved.getList("people", 10);
            var center = LogisticsRoster.position(saved);
            count = members.size();
            total = center.scale(count);
            for (int i=0; i<count; i++) damaged |= members.getCompound(i).getFloat("Health") < 20;
            arrived &= (force || close(center, target)) && !saved.contains("carrier76")
                    && !saved.getBoolean("aboard76") && !saved.getBoolean("firing75");
            if (recall && !saved.contains("carrier76")) destination(saved, target, true);
        }
        for (var member : FriendGroup.of(level, owner)) {
            if (!lease.equals(member.logistics) || !member.isAlive()) continue;
            if (squad != member.squad) return "LOST";
            total = total.add(member.position());
            count++;
            damaged |= member.getHealth() < member.getMaxHealth();
            arrived &= (force || close(member.position(), target) && Math.abs(member.getY() - target.y) <= 6)
                    && !member.isPassenger() && !member.isVehicle() && !member.busyTransport()
                    && member.hurtTime == 0 && !member.grenadeThrowActive() && !member.smokeReserved;
            if (recall && !member.isPassenger() && !member.busyTransport()) {
                if (!member.autonomous()) member.resetOrder(false);
                member.logisticsGoal = target;
                member.logisticsRecall = true;
            }
        }
        if (count == 0) return "LOST";
        LogisticsRoster.position(state, total.scale(1.0 / count));
        state.putBoolean("damaged", damaged || count < FriendRules.SQUAD);
        RegionOrders.remoteDirty(level);
        return arrived ? "ARRIVED" : "ACTIVE";
    }

    static void storeMembers(CompoundTag state, ListTag members, boolean serviced) {
        // A paid resupply heals the survivors. A camp or shore sortie never recreates casualties.
        if (serviced && !RadioInfantry.deployed(state) && !SeaLanding.deployed(state)) {
            state.remove("resting");
            return;
        }
        if (serviced) {
            for (int i=0; i<members.size(); i++) {
                var member = members.getCompound(i);
                member.putFloat("Health", Math.max(20F, member.getFloat("Health")));
            }
        }
        state.put("resting", members);
    }

    public boolean park(ServerLevel level, CompoundTag state, Vec3 target, boolean serviced) {
        return park(level,state,target,serviced,false);
    }

    public boolean park(ServerLevel level, CompoundTag state, Vec3 target, boolean serviced, boolean force) {
        if (force && (!state.getBoolean("recall") || serviced)) return false;
        if (!"ARRIVED".equals(inspect(level, state, target,force))) return false;
        UUID lease = state.getUUID("lease"), owner = state.getUUID("owner");
        var saved = find(rows, lease);
        var live = new ArrayList<FriendlySoldier>();
        var members = saved == null ? new ListTag() : saved.getList("people", 10).copy();
        for (var soldier : FriendGroup.of(level, owner)) {
            if (!lease.equals(soldier.logistics) || !soldier.isAlive()) continue;
            live.add(soldier);
            members.add(RemoteSquads.member(soldier, soldier.member));
        }
        if (members.isEmpty() || members.size() > FriendRules.SQUAD) return false;
        var seen = new HashSet<UUID>();
        for (int i=0; i<members.size(); i++) {
            var tag=members.getCompound(i);
            if (!tag.hasUUID("UUID") || !seen.add(tag.getUUID("UUID")) || !tag.hasUUID(FriendlySoldier.OWNER)
                    || !owner.equals(tag.getUUID(FriendlySoldier.OWNER))) return false;
        }
        if(!serviced && state.contains("footRecovery",10))
            state.getCompound("footRecovery").putBoolean("damaged",state.getBoolean("damaged"));
        storeMembers(state, members, serviced);
        if (saved != null) rows.remove(saved);
        for (var soldier : live) soldier.discard();
        RegionOrders.remoteDirty(level);
        return true;
    }
}
