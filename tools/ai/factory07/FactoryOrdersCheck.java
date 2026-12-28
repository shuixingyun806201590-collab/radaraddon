package com.yourname.radaraddon.company.tech;

import com.yourname.radaraddon.company.tech.WorldTechSavedData.LineState;
import com.yourname.radaraddon.factory.FactoryLink;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

import net.minecraft.server.level.ServerPlayer;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** Offline: exercise production slot selection, countdown, migration and the credit boundary.
 * Simulated logistics acknowledgements, no world, inventory, network or running server. */
public final class FactoryOrdersCheck {
    private static final UUID OWNER = UUID.randomUUID();

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static WorldTechSavedData reload(WorldTechSavedData data) {
        return WorldTechSavedData.load(data.save(new CompoundTag()));
    }

    private static LineState begin(List<LineState> lines, String id, int count) {
        var r = TechCatalog.builtinRecipes().get(id);
        int index = FactoryOrders.slot(lines, HeavyRecipes.isUnit(id), TechCatalog.FAB_LINES);
        check(index >= 0, "no slot for " + id);
        var line = lines.get(index);
        line.busy = true;
        line.recipeId = id;
        line.batchQty = count;
        line.ticksLeft = r.seconds() * 20 * count;
        line.order.putString("label", r.name());
        line.order.putString("out", r.outputId());
        line.order.putInt("duration", line.ticksLeft);
        line.order.putInt("amount", count * r.outputCount());
        return line;
    }

    private static void legacy() {
        var prior = new WorldTechSavedData();
        var old = prior.linesOf(OWNER);
        old.get(0).recipeId = "ind_rail";
        old.get(0).outputReady = 7;
        old.get(1).recipeId = "ecm_smk_ammo";
        old.get(1).batchQty = 64;
        old.get(1).busy = true;
        old.get(1).ticksLeft = 40;
        old.get(2).recipeId = "dev_payload_4";
        old.get(2).outputReady = 2;
        CompoundTag nbt = prior.save(new CompoundTag());
        var array = nbt.getList("lines", Tag.TAG_COMPOUND).getCompound(0).getList("ls", Tag.TAG_COMPOUND);
        while (array.size() > 3) array.remove(3);
        var data = WorldTechSavedData.load(nbt);
        var lines = data.linesOf(OWNER);
        check(lines.size() == 5 && FactoryOrders.slot(lines, true, 0) == 3, "old three-slot save");
        check(FactoryOrders.slot(lines, false, 99) == -1, "occupied FAB cannot spill into UNIT");
        check(!FactoryOrders.advance(lines.get(1)) && FactoryOrders.advance(lines.get(1)), "old timer");
        for (int i = 0; i < 3; i++) FactoryOrders.migrate(data, lines.get(i));
        check("minecraft:powered_rail".equals(lines.get(0).order.getString("out"))
                && lines.get(0).order.getInt("amount") == 42, "rail x6");
        check(lines.get(1).order.getInt("amount") == 512, "legacy 64 batches x8");
        check("radaraddon:cluster500_bomb".equals(lines.get(2).order.getString("out"))
                && lines.get(2).order.getInt("amount") == 2, "legacy dynamically registered output");
        lines.get(1).order.putInt("amount", 13);
        lines.get(1).outputReady = 13;
        data = reload(data);
        var partial = data.linesOf(OWNER).get(1);
        FactoryOrders.migrate(data, partial);
        check(partial.order.getInt("amount") == 13 && partial.outputReady == 13, "no double multiplier");
    }

    private static void pools() {
        var data = new WorldTechSavedData();
        var lines = data.linesOf(OWNER);
        var tank = begin(lines, "unit_n90m", 1);
        check(lines.get(3) == tank && tank.ticksLeft == 4800, "MBT 240s");
        check(FactoryOrders.slot(lines, true, 1) == 4, "second unit bay");
        var heli = begin(lines, "unit_rseji", 1);
        check(FactoryOrders.slot(lines, true, 3) == -1, "two independent unit bays");
        var cargo = begin(lines, "industrial_materials", 2);
        check(cargo == lines.get(0) && FactoryOrders.slot(lines, false, 1) == -1
                && FactoryOrders.slot(lines, false, 3) == 1, "park FAB cap");
        for (int second = 1; second <= 300; second++) {
            check(FactoryOrders.advance(cargo) == (second == 60), "two 30 second batches");
            check(FactoryOrders.advance(tank) == (second == 240), "tank timer");
            check(FactoryOrders.advance(heli) == (second == 300), "heli timer");
            if (second == 60) {
                check(cargo.outputReady == 2 && !cargo.busy && tank.ticksLeft == 3600
                        && heli.ticksLeft == 4800, "independent countdown");
                data = reload(data);
                lines = data.linesOf(OWNER);
                cargo = lines.get(0);
                tank = lines.get(3);
                heli = lines.get(4);
            }
        }
        check(tank.outputReady == 1 && heli.outputReady == 1
                && FactoryOrders.slot(lines, true, 3) == -1, "unclaimed products block slot reuse");
        check(FactoryOrders.slot(data.linesOf(UUID.randomUUID()), true, 1) == 3, "independent owners");
    }

    private static void frozenPort() {
        var data = new WorldTechSavedData();
        var line = begin(data.linesOf(OWNER), "ecm_cm_ammo", 16);
        CompoundTag port = new CompoundTag();
        port.putUUID("id", UUID.randomUUID());
        port.putLong("pos", 123456789L);
        port.putString("dim", "minecraft:overworld");
        line.order.put("port", port.copy());
        CompoundTag saved = data.save(new CompoundTag());
        line.order.getCompound("port").putLong("pos", 0);
        var restored = WorldTechSavedData.load(saved);
        restored.removedRecipeIds.add(line.recipeId);
        var held = restored.linesOf(OWNER).get(0);
        FactoryOrders.migrate(restored, held);
        check(held.order.getCompound("port").equals(port) && held.order.getInt("amount") == 64
                && held.order.getInt("duration") == held.ticksLeft && held.batchQty == 16, "frozen receiver and amount");
    }

    private static void retry(String recipe, String expectedKey) throws Exception {
        var original = FactoryLink.backend();
        var data = new WorldTechSavedData();
        var line = begin(data.linesOf(OWNER), recipe, 2);
        var r = TechCatalog.builtinRecipes().get(recipe);
        int amount = 2 * r.outputCount();
        int slot = data.linesOf(OWNER).indexOf(line);
        line.order = FactoryOrders.freeze(r, 2, "base.windward");
        check(line.order.hasUUID("ticket"), "missing receipt for " + recipe);
        UUID ticket = line.order.getUUID("ticket");
        line.ticksLeft = 20;
        var credited = new HashSet<UUID>();
        int[] calls = {0}, total = {0};
        var mock = new FactoryLink.Backend() {
            public String credit(MinecraftServer server, UUID owner, String base, String product, int count, UUID id) {
                check(OWNER.equals(owner) && expectedKey.equals(product)
                        && count == amount && ticket.equals(id), "credit identity");
                if ("base.redirect".equals(base)) return "conflicting receipt";
                check("base.windward".equals(base), "original base");
                if (++calls[0] == 1) return "full";
                if (credited.add(id)) total[0] += count;
                return "";
            }
            public CompoundTag bases(ServerPlayer p) { throw new AssertionError(); }
            public String validate(ServerPlayer p,String b,String key,int n) { throw new AssertionError(); }
            public CompoundTag scope(ServerPlayer p) { throw new AssertionError(); }
            public String select(ServerPlayer p,BlockPos c,int t,BlockPos a,BlockPos b) { throw new AssertionError(); }
            public CompoundTag terminal(ServerPlayer p,BlockPos c) { throw new AssertionError(); }
            public String action(ServerPlayer p,BlockPos c,String op,String key,int n) { throw new AssertionError(); }
            public CompoundTag map(ServerPlayer p) { throw new AssertionError(); }
        };
        try {
            FactoryLink.install(mock);
            check(FactoryOrders.tick(null, data) && calls[0] == 1 && line.outputReady == 2
                    && !line.busy && line.order.getString("hold").equals("full"), "failed credit held");
            check(!FactoryOrders.tick(null, data) && calls[0] == 1, "no runaway retries");
            var checkpoint = data.save(new CompoundTag());
            // Replay the same saved order after a simulated lost acknowledgement.
            for (int attempt = 0; attempt < 2; attempt++) {
                var order = WorldTechSavedData.load(checkpoint.copy()).linesOf(OWNER).get(slot);
                if (attempt == 1) {
                    check("conflicting receipt".equals(FactoryOrders.credit(null, OWNER, order, "base.redirect"))
                            && "base.windward".equals(order.order.getString("base"))
                            && ticket.equals(order.order.getUUID("ticket"))
                            && order.outputReady == 2, "failed redirect must preserve the saved receipt");
                }
                check(FactoryOrders.credit(null, OWNER, order, "").isEmpty(), "retry acknowledgement");
                check(order.outputReady == 0 && order.batchQty == 0 && order.order.isEmpty()
                        && order.recipeId.isEmpty() && !order.busy, "release only on confirmation");
            }
            check(calls[0] == 3 && total[0] == amount && credited.size() == 1, "stable ticket and idempotent mock");
        } finally {
            FactoryLink.install(original);
        }
    }

    public static void main(String[] args) throws Exception {
        check(FactoryOrders.fitting(64,64,64,63)==1,"one free in an existing stack");
        check(FactoryOrders.fitting(64,1,64,0)==1,"unstackable");
        check(FactoryOrders.fitting(5,64,64,64)==0,"full inventory");
        check(FactoryOrders.fitting(8,64,16,14)==2,"container limit");
        legacy();
        pools();
        frozenPort();
        retry("industrial_materials", "industrial_materials");
        retry("fuel_supply", "fuel_supply");
        retry("cbc_autocannon", "createbigcannons:autocannon_cartridge");
        retry("laser_aam", "radaraddon:laser_guided_missile");
        retry("dev_tactical_6", "radaraddon:kh38mt");
        for (String id : List.of("cbc_autocannon", "laser_aam", "dev_tactical_6", "dev_tactical_2")) {
            var r = TechCatalog.builtinRecipes().get(id);
            var physical = FactoryOrders.freeze(r, 2, id.equals("dev_tactical_2") ? "base.windward" : "");
            check(!physical.contains("base") && !physical.contains("ticket") && !physical.contains("product")
                    && physical.getInt("amount") == 2 * r.outputCount()
                    && physical.getString("out").equals(r.outputId()), "physical fallback for " + id);
        }
        retry("unit_rseji_agm","rseji-AGM");
        retry("unit_rseji_tv","rseji-tv");
        retry("unit_rseji_kh38","rseji-kh38");
        System.out.println("PASS production timers, pools, old NBT, frozen receiver, retry and mock ticket replay");
    }
}
