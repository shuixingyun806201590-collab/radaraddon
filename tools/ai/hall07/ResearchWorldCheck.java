package com.yourname.radaraddon.company.tech;

import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.List;
import java.util.UUID;

/** Offline Forge 1.20.1 check. Uses only in-memory NBT and the actual catalogue, gates and wire codec. */
public final class ResearchWorldCheck {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static WorldTechSavedData roundTrip(WorldTechSavedData data) {
        return WorldTechSavedData.load(data.save(new CompoundTag()));
    }

    public static void main(String[] args) {
        var old = new WorldTechSavedData();
        old.node("dev_naval").complete = true;
        old.node("msl_pads").complete = true;
        old.node("msl_pads").chequePts = 18;
        old.node("msl_pads").rpPts = 12;
        old.node("msl_rkt").chequePts = 12;
        old.node("msl_rkt").rpPts = 9;
        old.node("msl_rkt").timePts = 330;
        old.node("msl_ir").chequePts = 440;
        old.node("msl_ir").rpPts = 8;
        old.node("msl_ir").timePts = 100;
        var user = UUID.randomUUID();
        old.linesOf(user).get(0).recipeId = "torp_he";
        old.linesOf(user).get(0).outputReady = 5;
        var migrated = roundTrip(old);
        check(migrated.node("msl_ir").chequePts == 450 && migrated.node("msl_ir").rpPts == 10
                && migrated.node("msl_ir").timePts == 300, "recover investment");
        check(migrated.node("msl_rkt").chequePts == 2 && migrated.node("msl_rkt").rpPts == 7
                && migrated.node("msl_rkt").timePts == 130, "preserve overflow");
        check(!migrated.nodes.containsKey("msl_rkt_mlrs"), "no split duplication");
        var twice = roundTrip(migrated);
        check(twice.save(new CompoundTag()).equals(migrated.save(new CompoundTag())), "idempotent load");
        check(WorldTechOps.recipeUnlocked(twice, "dev_naval_5"), "previous SM-6 cell");
        check(!WorldTechOps.recipeUnlocked(twice, "dev_ocean_5"), "no upgrade to free SM-6");
        check(WorldTechOps.recipeUnlocked(twice, "pads_cell"), "old fixed launcher");
        twice.node("msl_pads").chequePts = 450;
        twice.node("msl_pads").rpPts = 10;
        check(!WorldTechOps.recipeUnlocked(twice, "pads_cell"), "new kit excludes fixed launchers");
        check(!WorldTechOps.recipeUnlocked(twice, "torp_he")
                && "radaraddon:highexplosivetorpedoitem".equals(TechCatalogSeed.retiredOrderOutput(twice.linesOf(user).get(0).recipeId))
                && twice.linesOf(user).get(0).outputReady == 5, "retired orders");
        var custom = new WorldTechSavedData();
        custom.node("dev_scan").chequePts = 87;
        custom.overlays.put("radar_airborne", TechCatalog.builtinNodes().get("radar_airborne"));
        custom.node("dev_array").chequePts = 45;
        custom.removedIds.add("dev_recovery");
        var after = roundTrip(custom);
        check(after.node("dev_scan").chequePts == 87 && !after.nodes.containsKey("radar_airborne")
                && after.node("dev_array").chequePts == 45 && !after.nodes.containsKey("dev_recovery"), "OP precedence");
        var hangar = new WorldTechSavedData();
        hangar.node("dev_landing").chequePts = 120;
        var restored = roundTrip(hangar);
        check(restored.node("dev_landing").chequePts == 120 && !restored.nodes.containsKey("dev_wheel"),
                "partial landing investment must not fund the wheel bundle");
        var aircraft = new WorldTechSavedData();
        aircraft.node("dev_landing").complete = true;
        aircraft.node("dev_rack").chequePts = 35;
        var prior = roundTrip(aircraft);
        check(WorldTechOps.recipeUnlocked(prior,"dev_landing_1") && WorldTechOps.recipeUnlocked(prior,"dev_landing_3")
                && !WorldTechOps.recipeUnlocked(prior,"dev_wheel_0"), "old aircraft retain only the basic pair");
        check(prior.node("bmb_med").chequePts == 35 && !prior.nodes.containsKey("msl_ir"), "old rack credit stays put");
        prior.overlays.put("dev_landing", TechCatalog.builtinNodes().get("dev_landing"));
        check(!WorldTechOps.recipeUnlocked(prior,"dev_landing_1"), "custom gear pack precedence");
        var entry = new WorldTechSavedData();
        for (String id : List.of("radar_search", "dev_wheel", "msl_ir")) entry.node(id).complete = true;
        for (String id : List.of("tracking_radar", "dev_landing_1", "dev_landing_3", "dev_rack_0", "bmb_he"))
            check(WorldTechOps.recipeUnlocked(entry,id), "starter product "+id);
        for (String id : List.of("pads_cell","radar_fueler","dev_landing_0","dev_landing_2","dev_rack_1"))
            check(!WorldTechOps.recipeUnlocked(entry,id), "later product "+id);
        var fresh = new WorldTechSavedData();
        for (String id : List.of("ind_build", "radar_airborne", "radar_search", "msl_pads", "radar_sonar")) {
            check(WorldTechOps.unlocked(fresh,id), "parallel opening "+id);
            fresh.node(id).chequePts = 1;
        }
        check(!WorldTechOps.unlocked(fresh, "ind_tools") && !WorldTechOps.unlocked(fresh,"dev_wheel"), "prereqs and phase");
        for (String id : List.of("ind_build", "radar_search", "radar_sonar")) fresh.node(id).complete=true;
        check(WorldTechOps.unlocked(fresh,"ind_tools") && WorldTechOps.unlocked(fresh,"dev_wheel"), "advance and backfill");
        check(TechCatalog.node(fresh,"bmb_nuke").extraMats().equals(List.of(TechCatalog.cost("minecraft:diamond",3)))
                && TechCatalog.node(fresh,"msl_ncruise").extraMats().equals(List.of(TechCatalog.cost("minecraft:diamond",2))), "diamond costs");

        var snap = new TechSnapshot();
        for (var n : TechCatalog.merged(fresh).values()) {
            var v = new TechSnapshot.NodeView();
            v.id=n.id(); v.name=n.name(); v.branch=n.branch(); v.prereqs.addAll(n.prereqs());
            v.unlocked=WorldTechOps.unlocked(fresh,n.id()); v.complete=fresh.node(n.id()).complete;
            v.chequeNeed=n.chequeNeed(); v.rpNeed=n.rpNeed(); v.timeNeed=n.timeNeed(); v.matNeed=n.extraMatTotal();
            v.unlockRecipe=n.unlockRecipe(); v.iconId=n.iconId(); v.col=n.col(); v.row=n.row();
            v.blurb=n.blurb(); v.media=n.media(); v.extraMats.addAll(n.extraMats());
            var product=TechCatalog.recipe(fresh,v.unlockRecipe);
            if (List.of("ind_build","ind_tools","ind_freight","ind_control").contains(v.id)) {
                check(v.unlockRecipe.isEmpty() && v.iconId.startsWith("radaraddon:"), "industry gate "+v.id);
            } else if ("army_logistics".equals(v.branch)) {
                check(v.unlockRecipe.isEmpty() || product!=null && product.techId().equals(v.id), "army gate "+v.id);
            } else {
                check(product!=null && product.techId().equals(v.id) && product.outputId().equals(v.iconId), "representative "+v.id);
            }
            snap.nodes.add(v);
        }
        for (var r : TechCatalog.recipes(fresh)) {
            var v = new TechSnapshot.RecipeView();
            v.id=r.id(); v.name=r.name(); v.techId=r.techId(); v.inputs.addAll(r.inputs());
            v.outputId=r.outputId(); v.outputCount=r.outputCount(); v.seconds=r.seconds();
            v.unlocked=WorldTechOps.recipeAvailable(fresh,r);
            snap.recipes.add(v);
        }
        for (int i=0;i<TechCatalog.MAX_LINES;i++) snap.lines.add(new TechSnapshot.LineView());
        boolean army=TechCatalog.isBuiltin("army_fob_base");
        check(snap.nodes.size()==(army?48:45) && snap.recipes.size()==(army?396:374),"runtime catalogue");
        check(snap.recipes.stream().filter(r->HeavyRecipes.category(r.id)==0 && r.techId.isEmpty() && r.unlocked)
                .count()==2, "raw material gates");
        check(snap.recipes.stream().filter(r->HeavyRecipes.isUnit(r.id)).count()==(army?17:0), "unit gates");
        check(TechCatalogSeed.retiredOrderCount("ind_rail")==6 && TechCatalogSeed.retiredOrderCount("eng_signal")==6
                && "minecraft:observer".equals(TechCatalogSeed.retiredOrderOutput("ind_sensor")), "retired industry orders");
        int payload=wire(snap);
        for (int i=0;i<TechCatalog.MAX_CUSTOM;i++) {
            var extra = new TechSnapshot.RecipeView();
            extra.id="extra_"+i; extra.name="OP "+i; extra.techId="ind_build";
            extra.outputId="radaraddon:extra_"+i; extra.inputs.add(TechCatalog.cost(HeavyRecipes.MATERIALS,1));
            extra.seconds=20;
            snap.recipes.add(extra);
        }
        System.out.println("PASS old NBT, investments, retired orders, OP overlays, shared gates, diamonds, default payload "
                +payload+" bytes, plus 32 custom recipes "+wire(snap)+" bytes");
    }

    private static int wire(TechSnapshot snap) {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            snap.write(buf);
            int size=buf.readableBytes();
            check(size<1048576,"S2C custom payload");
            var decoded=TechSnapshot.read(buf);
            check(!buf.isReadable() && decoded.recipes.size()==snap.recipes.size() && decoded.nodes.size()==snap.nodes.size(), "wire boundaries");
            decoded.installClientCatalog();
            for (var r:snap.recipes) {
                var decodedRecipe = TechCatalog.recipe(r.id);
                check(decodedRecipe.techId().equals(r.techId) && decodedRecipe.outputId().equals(r.outputId)
                        && decodedRecipe.inputs().equals(r.inputs)
                        && decodedRecipe.outputCount()==r.outputCount && decodedRecipe.seconds()==r.seconds, r.id);
            }
            return size;
        } finally {
            buf.release();
        }
    }
}
