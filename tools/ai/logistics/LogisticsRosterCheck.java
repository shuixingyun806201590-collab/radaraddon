package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.FriendRules;
import com.yourname.radaraddon.campaign.soldier.RemoteSquads;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;

/** Offline Forge classpath, actual Minecraft NBT codec. Does not open a world. */
public final class LogisticsRosterCheck {
    private static int assertions;

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        assertions++;
    }

    private static CompoundTag reload(CompoundTag source) throws Exception {
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(source, out);
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }

    public static void main(String[] args) throws Exception {
        var owner = UUID.randomUUID();
        var id = UUID.randomUUID();
        var lease = UUID.randomUUID();
        var state = new CompoundTag();
        state.putUUID("owner", owner);
        state.putUUID("unit", id);
        state.putString("model", "infantry");
        check(LogisticsRoster.key(state).isEmpty(), "parked units have no radio key");
        state.putUUID("lease", lease);
        int number = FriendRules.SQUAD_BASE + 800;
        state.putInt("squad", number);
        var from = new Vec3(143.25, 69, -2098.25);
        LogisticsRoster.position(state, from);
        state.putBoolean("damaged", true);
        state = reload(state);
        check(LogisticsRoster.position(state).equals(from), "signed world position");
        check(LogisticsRoster.key(state).equals("F" + number), "infantry radio key");
        check(LogisticsRoster.damaged(null, state), "damage survives reload");
        check(!LogisticsRoster.recall(null, state, from), "no world recall denied");
        check(!LogisticsRoster.park(null, state, from, true), "no world renovation denied");
        check(!LogisticsRoster.start(null, state, id, owner, "infantry", from, from), "no world dispatch denied");

        var row = new CompoundTag();
        row.putUUID("owner", owner);
        row.putUUID("FobDeployment", lease);
        row.putBoolean("FobRecall", true);
        row.putInt("id", number);
        row.putInt("town", -1);
        LogisticsRoster.position(row, from);
        row.putDouble("gx", 807);
        row.putDouble("gz", 808);
        var people = new ListTag();
        for (int i=0; i<4; i++) {
            var member = new CompoundTag();
            member.putUUID("UUID", UUID.randomUUID());
            member.putUUID("FsOwner", owner);
            member.putInt("index74", i);
            member.putFloat("Health", i == 2 ? 8 : 20);
            people.add(member);
        }
        row.put("people", people);
        var ledger = new CompoundTag();
        var outside = new ListTag();
        outside.add(row);
        ledger.put("outside74", outside);
        var original = people.getCompound(2).getUUID("UUID");
        for (int attempt=0; attempt<4; attempt++) {
            RemoteSquads groups = new RemoteSquads();
            groups.load(reload(ledger));
            check(groups.count(owner, -1) == 4, "no restoration of fallen members");
            check(groups.count(UUID.randomUUID(), -1) == 0, "other owner cannot claim");
            check(FriendRules.nextSquadId() > number, "restored id reserved");
            groups.collect(p -> check(p.key().equals("F" + number) && owner.equals(p.owner()), "radio sees owner"));
            ledger = new CompoundTag();
            groups.write(ledger);
            var saved = ledger.getList("outside74", 10);
            check(saved.size() == 1, "exactly one virtual party");
            var body = saved.getCompound(0);
            check(lease.equals(body.getUUID("FobDeployment")) && body.getBoolean("FobRecall"), "recall persisted");
            check(body.getDouble("gx") == 807 && body.getDouble("gz") == 808, "destination persisted");
            var hurt = body.getList("people", 10).getCompound(2);
            check(original.equals(hurt.getUUID("UUID")) && hurt.getFloat("Health") == 8, "wounds and UUID retained");
        }
        state.putString("model", "n90m");
        state.putLong("body", 900);
        check(LogisticsRoster.key(reload(state)).equals("T" + lease), "tank key uses lease, not VS id");
        state.putUUID("lease", UUID.randomUUID());
        check(!LogisticsRoster.key(state).equals("T" + lease), "reused ship id cannot alias old key");
        for (var model : List.of("squad", "infantry", "ifv8", "n54", "n90m", "z90m", "n1000")) {
            state.putString("model", model);
            var kit = LogisticsRoster.ammo(null, state);
            check(!kit.isEmpty() && kit.values().stream().allMatch(n -> n > 0), model + " production kit");
            check(kit.keySet().stream().allMatch(k -> k.startsWith("radaraddon:") || k.startsWith("createbigcannons:")), "no abstract ammunition");
            check(kit.getOrDefault("createbigcannons:ap_shot", 0).equals(kit.getOrDefault("createbigcannons:big_cartridge", 0)), "paired charges");
        }
        check(LogisticsRosterAmmo.loadout("n1000").get("createbigcannons:ap_shot") == 4, "four CBC barrels");
        check(LogisticsRosterAmmo.loadout("z90m").get("radaraddon:ur77_line_charge") == 2, "both UR-77 racks");
        check(LogisticsRosterAmmo.loadout("ifv8").get("radaraddon:ammobox_1") == 5, "IFV loaded box and reserve");
        check(LogisticsRosterAmmo.loadout("truck").isEmpty(), "unarmed truck");
        System.out.println("LogisticsRosterCheck OK " + assertions);
    }
}
