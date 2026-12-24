package com.yourname.radaraddon.vehicle.wheel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties;
import com.yourname.radaraddon.bread.rpg.BreadRpgBlockBreak;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Actual production entry and complete native damage/plate/row/unwind classes. */
public final class RpgTrackChecks {
    private static int assertions, scenarios, failures;

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }

    private static void equal(double expected, double actual, String message) {
        check(Math.abs(expected - actual) < 1e-9, message + ": expected=" + expected + ", actual=" + actual);
    }

    private static void scenario(String name, Runnable test) {
        scenarios++;
        reset();
        try {
            test.run();
            System.out.println("PASS " + name);
        } catch (Throwable error) {
            failures++;
            System.out.println("FAIL " + name + " " + error);
            error.printStackTrace(System.out);
        }
    }

    private static void reset() {
        GroundGuardCasualties.hits.clear();
        TrackDamageFx.hits = TrackDamageFx.breaks = 0;
        TrackDamageFx.lastAt = null;
        VsPhysics.offset = Vec3.ZERO;
        VsPhysics.wakeCalls = 0;
        TrackRowWatch.clear();
    }

    private static BlockState solid(String id, float resistance) {
        Block b = new Block(id);
        b.resistance = resistance;
        return new BlockState(b);
    }

    private static BlockHitResult hit(BlockPos pos, Vec3 at) {
        return new BlockHitResult(at, Direction.EAST, pos, false);
    }

    private static BlockHitResult side(BlockPos pos) {
        return hit(pos, new Vec3(pos.getX() + 1, pos.getY() + 0.5, pos.getZ() + 0.5));
    }

    private static final class Row {
        final ServerLevel level;
        final TrackBlock block;
        final TrackBlockEntity[] cells;
        final TrackBlockEntity lead;

        Row(WheelKind kind, int count, boolean ship) {
            this(new ServerLevel(), kind, count, new BlockPos(ship ? 1000 : 0, 1, 0));
            if (ship) VsPhysics.offset = new Vec3(-1000, 0, 0);
        }

        Row(ServerLevel level, WheelKind kind, int count, BlockPos start) {
            this.level = level;
            block = new TrackBlock(kind);
            cells = new TrackBlockEntity[count];
            for (int i = 0; i < count; i++) {
                BlockPos p = start.offset(0, 0, i);
                BlockState s = block.state(i > 0, i < count - 1);
                TrackBlockEntity t = new TrackBlockEntity(p, s);
                t.visComp = t.dispComp = t.prevComp = kind.sag * kind.travel;
                t.visRoll = 0;
                cells[i] = t;
                level.put(p, s, t);
            }
            lead = cells[count - 1];
            WheelLevelProbe.ground = start.getY() + TrackPose.HUB_Y / 16.0 - kind.radius;
        }

        void tick() {
            level.time++;
            for (TrackBlockEntity t : cells) t.tick();
        }

        BlockPos target() { return cells[cells.length / 2].getBlockPos(); }

        BlockHitResult impact() {
            BlockHitResult local = side(target());
            return hit(target(), target().getX() >= 1000 ? local.getLocation().add(VsPhysics.offset) : local.getLocation());
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            lead.write(tag, false);
            return tag;
        }

        void supportsRemain() {
            for (TrackBlockEntity t : cells) {
                check(level.getBlockEntity(t.getBlockPos()) == t, "Native block entity retained");
                check(level.getBlockState(t.getBlockPos()).getBlock() == block, "Track support block retained");
            }
            equal(0, level.droppedItems, "No block items dropped");
        }
    }

    private static void direct(WheelKind kind, boolean heat) {
        Row row = new Row(kind, 5, false);
        equal(100, row.lead.plateWorst(), "Native plates initially intact");
        int removed = BreadRpgBlockBreak.apply(row.level, row.impact(), new Vec3(-1, 0, 0), heat);
        equal(0, removed, "Damaged running gear is not a removed block");
        row.supportsRemain();
        equal(0, row.lead.plateWorst(), "Actual TrackPlates HP reaches zero");
        equal(1, TrackDamageFx.hits, "Origin receives one native hit");
        equal(1, TrackDamageFx.breaks, "Native track break effect emitted once");
        check(TrackDamageFx.lastHeat == heat, "Native effect carries correct warhead kind");
        equal(1, GroundGuardCasualties.hits.stream().filter(row.target()::equals).count(), "Direct core-hook boundary called once");
        row.tick();
        equal(TrackDamage.BROKEN, row.lead.rowState(), "Actual row tick reports broken belt");
        check(row.lead.unwind() != null, "Actual TrackUnwind is created by native row tick");
        check((row.lead.trackFlags() & WheelCommand.TRACK_NO_DRIVE) != 0, "Native drive flags disable broken row");
        CompoundTag tag = row.save();
        check(tag.getIntArray("TrackPlateDmg").length > 0, "Damaged plates are saved by native BE");
        check(tag.getLongArray("TrackUnwindData").length > 0, "Native chain state is saved");
        Row restored = new Row(kind, 5, false);
        restored.lead.read(tag, false);
        equal(0, restored.lead.plateWorst(), "Native damaged plate HP survives NBT restore");
        check(restored.lead.unwind() != null, "Native unwind state survives NBT restore");
    }

    private static void throwAfterMotion(WheelKind kind, boolean heat) {
        Row row = new Row(kind, 5, true);
        check(BreadRpgBlockBreak.apply(row.level, row.impact(), new Vec3(-1, 0, 0), heat) == 0, "VS track is not deleted");
        row.tick();
        equal(TrackDamage.BROKEN, row.lead.rowState(), "VS row breaks through native damage");
        equal(1, TrackRowWatch.disabled(71), "Native row watch reports disabled drive");
        TrackUnwind nativeUnwind = row.lead.unwind();
        check(nativeUnwind != null, "Native unwind instance, not test surrogate");
        int ticks = 0;
        for (; ticks < 900 && !row.lead.beltOff(); ticks++) {
            // Controlled VS body motion and flat terrain; production TrackUnwind does every chain step.
            VsPhysics.offset = VsPhysics.offset.add(0, 0, -0.05);
            for (TrackBlockEntity t : row.cells) t.lastSpeedAlong = 1;
            row.tick();
        }
        check(row.lead.beltOff(), "Native chain completes and throws after motion; ticks=" + ticks + ", state=" + nativeUnwind.state());
        equal(TrackDamage.OFF, row.lead.rowState(), "Native finished row is OFF");
        equal(1, row.level.spawned.size(), "Native finishThrow registers exactly one thrown chain entity");
        check(row.level.spawned.get(0) instanceof ThrownTrackEntity, "Entity boundary receives thrown chain");
        ThrownTrackEntity thrown = (ThrownTrackEntity) row.level.spawned.get(0);
        check(thrown.links() > 4, "Native chain contains physical links");
        check(thrown.hp != null, "Native throw transfers surviving plate HP to entity boundary");
        for (int i = 0; i < thrown.links(); i++) {
            Vec3 p = thrown.linkPos(i);
            check(Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z), "Native chain link coordinates are finite");
            // The broken plate is omitted at TrackUnwind.GAP; compare surviving links by native ring mapping.
            equal(row.lead.plateHp(nativeUnwind.ringPlate(thrown.chain.tag(i))), thrown.hp[i], "Thrown plate HP follows native chain-to-ring mapping");
        }
        row.supportsRemain();
        int spawned = row.level.spawned.size();
        for (int i = 0; i < 3; i++) {
            BreadRpgBlockBreak.apply(row.level, row.impact(), new Vec3(-1, 0, 0), heat);
            row.tick();
        }
        equal(spawned, row.level.spawned.size(), "Repeated RPG on thrown track creates no duplicate debris");
        row.supportsRemain();
        System.out.println("METRIC " + kind + " " + (heat ? "HEAT" : "HE") + " native_ticks=" + ticks + " links=" + thrown.links());
    }

    private static void highResistance(boolean heat) {
        Row row = new Row(WheelKind.TRACK_HEAVY, 5, false);
        row.block.resistance = 1200;
        BlockPos behind = row.target().west();
        row.level.put(behind, solid("test:iron", 6), null);
        equal(0, BreadRpgBlockBreak.apply(row.level, row.impact(), new Vec3(-1, 0, 0), heat), "High-resistance support is not removed");
        equal(0, row.lead.plateWorst(), "Direct warhead still damages native belt");
        check(!row.level.getBlockState(behind).isAir(), "HEAT block budget does not penetrate expensive support");
        row.supportsRemain();
    }

    private static void splash() {
        ServerLevel level = new ServerLevel();
        BlockPos p = new BlockPos(0, 1, 0);
        level.put(p, solid("test:iron", 6), null);
        List<Row> nearby = new ArrayList<>();
        for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            if (y == 0 && z == 0) continue;
            nearby.add(new Row(level, WheelKind.TRACK_LIGHT, 1, p.offset(0, y, z)));
        }
        equal(1, BreadRpgBlockBreak.apply(level, side(p), new Vec3(-1, 0, 0), false), "HE removes only direct ordinary block");
        for (Row row : nearby) {
            equal(100, row.lead.plateWorst(), "HE splash leaves track HP intact");
            row.supportsRemain();
        }
        equal(0, TrackDamageFx.hits, "HE neighbours never enter native impact damage");
        equal(1, GroundGuardCasualties.hits.size(), "No critical-hit callback for excluded splash tracks");
    }

    private static void penetration() {
        ServerLevel level = new ServerLevel();
        BlockPos p = new BlockPos(0, 1, 0);
        for (int x = 0; x < 5; x++) level.put(p.offset(x, 0, 0), solid("test:iron", 6), null);
        Row track = new Row(level, WheelKind.TRACK_LIGHT, 1, p.east());
        equal(3, BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true), "HEAT removes three ordinary cells, damages one track within four-cell budget");
        track.supportsRemain();
        equal(0, track.lead.plateWorst(), "Selected penetrated track receives native plate damage");
        check(!level.getBlockState(p.offset(4, 0, 0)).isAir(), "Fifth cell survives unchanged budget");
        equal(1, TrackDamageFx.hits, "Penetrated track receives one hit");
        equal(4, GroundGuardCasualties.hits.size(), "Only actual origin and three selected cells notify critical hit");
        check(!GroundGuardCasualties.hits.contains(p.offset(4, 0, 0)), "No core hit behind exhausted budget");
    }

    private static void infantryBreach() {
        BlockPos p = new BlockPos(1000, 1, 0);
        for (String mode : List.of("ordinary", "track", "core", "era", "cage", "protected", "resistant", "terrain")) {
            ServerLevel l = new ServerLevel();
            BlockPos start = mode.equals("terrain") ? new BlockPos(5, 1, 0) : p;
            BlockState core = solid("test:core", 6);
            for (int i = 0; i < 4; i++) l.put(start.offset(i, 0, 0), solid("test:iron", 6), null);
            switch (mode) {
                case "track" -> new Row(l, WheelKind.TRACK_LIGHT, 1, start.east());
                case "core" -> l.put(start.east(), core, null);
                case "era" -> l.getBlockState(start.east()).tags.add(BreadRpgBlockBreak.ERA);
                case "cage" -> l.getBlockState(start).tags.add(BreadRpgBlockBreak.FENCE_ARMOR);
                case "protected" -> l.protectedCells.add(start);
                case "resistant" -> l.put(start, solid("test:obsidian", 30), null);
            }
            List<Object> charges = new ArrayList<>();
            int n = BreadRpgBlockBreak.apply(l, side(start), new Vec3(1, 0, 0), true, s -> s == core, charges::add);
            if (mode.equals("ordinary")) {
                equal(4, n, "Four hull cells removed");
                check(charges.equals(List.of(VsPhysics.SHIP)), "Exactly one debit to struck hull");
            } else check(charges.isEmpty(), "No secondary hull debit for " + mode);
            if (mode.equals("track")) equal(1, TrackDamageFx.hits, "Native track damage still runs once");
        }
    }

    private static void armorStops(boolean era) {
        ServerLevel level = new ServerLevel();
        BlockPos p = new BlockPos(0, 1, 0);
        BlockState panel = solid(era ? "test:era" : "test:cage", 6);
        panel.tags.add(era ? BreadRpgBlockBreak.ERA : BreadRpgBlockBreak.FENCE_ARMOR);
        level.put(p, panel, null);
        Row track = new Row(level, WheelKind.TRACK_LIGHT, 1, p.east());
        equal(1, BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true), "ERA/cage consumes the selected hit cell");
        equal(100, track.lead.plateWorst(), "ERA/cage still stops jet before track");
        equal(0, TrackDamageFx.hits, "No native damage behind stopping armor");
        track.supportsRemain();
    }

    private static void protectedTrack() {
        Row row = new Row(WheelKind.TRACK_LIGHT, 5, false);
        row.level.protectedCells.add(row.target());
        equal(0, BreadRpgBlockBreak.apply(row.level, row.impact(), new Vec3(-1, 0, 0), true), "Protected surface is not removed");
        equal(100, row.lead.plateWorst(), "Protected track receives no damage");
        equal(0, TrackDamageFx.hits, "Surface protection precedes native damage");
        equal(0, GroundGuardCasualties.hits.size(), "Protected direct impact never reaches critical-hit hook");
        row.supportsRemain();
    }

    private static void ordinary() {
        ServerLevel level = new ServerLevel();
        BlockPos p = new BlockPos(0, 1, 0);
        for (int x = 0; x < 6; x++) level.put(p.offset(x, 0, 0), solid("test:iron", 6), null);
        equal(4, BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true), "Ordinary HEAT still removes four iron blocks");
        equal(0, level.droppedItems, "Ordinary damage still has no block drops");
        check(!level.getBlockState(p.offset(4, 0, 0)).isAir(), "Ordinary fifth cell survives");
        equal(0, TrackDamageFx.hits, "Ordinary block never enters track pipeline");
        GroundGuardCasualties.hits.clear();
        level.put(p, solid("test:obsidian", 1200), null);
        equal(0, BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true), "Obsidian budget rule unchanged");
        GroundGuardCasualties.hits.clear();
        equal(0, BreadRpgBlockBreak.apply(level, null, new Vec3(1, 0, 0), true), "Airburst damages no cells");
        level.live = false;
        equal(0, BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true), "Fake level remains inert");
    }

    private static void coreHookSelection() {
        ServerLevel level = new ServerLevel();
        BlockPos p = new BlockPos(0, 1, 0);
        for (int x = 0; x < 5; x++) level.put(p.offset(x, 0, 0), solid("test:iron", 6), null);
        BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true);
        check(GroundGuardCasualties.hits.equals(List.of(p, p.east(), p.offset(2, 0, 0), p.offset(3, 0, 0))), "Critical hook receives actual origin once, then only selected cells");
        GroundGuardCasualties.hits.clear();
        level.put(p, solid("test:obsidian", 1200), null);
        BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true);
        check(GroundGuardCasualties.hits.equals(List.of(p)), "Direct core contact is reported before block budget");
        GroundGuardCasualties.hits.clear();
        BlockState era = solid("test:era", 6); era.tags.add(BreadRpgBlockBreak.ERA);
        level.put(p, era, null);
        BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true);
        check(GroundGuardCasualties.hits.equals(List.of(p)), "Critical hook never reaches behind stopping ERA");
        GroundGuardCasualties.hits.clear();
        level.put(p, solid("radaraddon:ground_ai_core", 1200), null);
        level.protectedCells.add(p);
        BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true);
        check(GroundGuardCasualties.hits.isEmpty(), "Protected core contact is rejected before the critical-hit hook");
        level.protectedCells.clear();
        level.getBlockState(p).getBlock().destroySpeed = -1;
        BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true);
        check(GroundGuardCasualties.hits.isEmpty(), "Unbreakable direct cell never reaches the critical-hit hook");
        level.states.remove(p);
        BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true);
        check(!GroundGuardCasualties.hits.contains(p), "Stale hit whose origin is air has no direct core contact");
        GroundGuardCasualties.hits.clear();
        BreadRpgBlockBreak.apply(level, null, new Vec3(1, 0, 0), true);
        check(GroundGuardCasualties.hits.isEmpty(), "Airburst has no critical contact");
        level.live = false;
        BreadRpgBlockBreak.apply(level, side(p), new Vec3(1, 0, 0), true);
        check(GroundGuardCasualties.hits.isEmpty(), "Fake level has no critical contact");
    }

    private static void missingEntity() {
        Row row = new Row(WheelKind.TRACK_LIGHT, 1, false);
        row.level.blocks.remove(row.target());
        equal(0, BreadRpgBlockBreak.apply(row.level, row.impact(), new Vec3(-1, 0, 0), true), "Missing BE never allows destructive fallback");
        check(row.level.getBlockState(row.target()).getBlock() == row.block, "Unresolved track support is protected");
        equal(0, TrackDamageFx.hits, "No invented native damage for missing BE");
    }

    private static void giant(boolean heat) {
        ServerLevel level = new ServerLevel();
        BlockPos p = new BlockPos(1000, 1, 0);
        VsPhysics.offset = new Vec3(-1000, 0, 0);
        BlockState s = solid("test:giant_track", 1200);
        GiantSprocketBlockEntity master = new GiantSprocketBlockEntity(p, s);
        level.put(p, s, master);
        Vec3 local = new Vec3(1001, 1.15, 0.75);
        equal(0, BreadRpgBlockBreak.apply(level, hit(p, local.add(VsPhysics.offset)), new Vec3(-1, 0, 0), heat), "Giant support is not removed");
        equal(1, master.hits, "Native GiantArmor delegates exactly once to master boundary");
        equal(TrackDamage.damage(TrackDamage.HEAT, false, false), master.damage, "Giant damage keeps native warhead amount");
        check(master.heat == heat && !master.small && !master.force, "Giant master flags preserve native pipeline");
        check(master.at.distanceToSqr(local) < 1e-12, "VS giant impact is converted to ship coordinates");
        check(level.getBlockState(p) == s, "Giant block survives impact");
    }

    private static void legacyHeat() {
        Row row = new Row(WheelKind.TRACK_LIGHT, 5, false);
        check(TrackArmor.heat(row.level, row.target(), side(row.target()).getLocation()), "Legacy heat API still accepts track");
        equal(0, row.lead.plateWorst(), "Legacy HEAT still damages native plate");
        check(TrackDamageFx.lastHeat, "Legacy heat effect retained");
        ServerLevel level = new ServerLevel();
        BlockPos p = new BlockPos(1, 1, 1);
        BlockState s = solid("test:giant_track", 6);
        GiantSprocketBlockEntity master = new GiantSprocketBlockEntity(p, s);
        level.put(p, s, master);
        check(GiantArmor.heat(level, p, null), "Legacy giant HEAT API retained");
        equal(120, master.damage, "Legacy giant damage unchanged");
        check(master.heat, "Legacy giant heat effect retained");
    }

    private static void cbcAndExplosion() {
        Row row = new Row(WheelKind.TRACK_LIGHT, 5, false);
        Entity he = new Entity(row.level); he.type = "cbc:he_shell";
        equal(TrackArmorBridge.IMMUNE, TrackArmorBridge.cbc(he, row.target(), side(row.target()).getLocation(), true), "CBC HE remains immune on intact track");
        equal(100, row.lead.plateWorst(), "CBC HE does not borrow RPG direct-hit extension");
        Entity ap = new Entity(row.level); ap.type = "cbc:ap_shot";
        Vec3 beltAt = new Vec3(row.target().getX() + 1, row.target().getY() + 0.9, row.target().getZ() + 0.5);
        equal(TrackArmorBridge.AP_THROUGH, TrackArmorBridge.cbc(ap, row.target(), beltAt, true), "CBC AP still enters native armor path");
        row.tick();
        equal(TrackDamage.BROKEN, row.lead.rowState(), "CBC AP still breaks native row");
        equal(TrackArmorBridge.NOT_TRACK, TrackArmorBridge.cbc(ap, row.target(), beltAt, true), "CBC second-shot destruction rule remains unchanged");
        TrackShellScope.enter(ap);
        try {
            check(!TrackShellScope.blocks(row.level, row.target(), net.minecraft.world.level.Level.AIR), "CBC scope still permits later destruction of broken track");
        } finally { TrackShellScope.exit(); }
        BlockPos ordinary = row.target().east();
        row.level.put(ordinary, solid("test:iron", 6), null);
        List<BlockPos> blast = new ArrayList<>(List.of(row.target(), row.cells[0].getBlockPos(), ordinary));
        TrackExplosionGuard.filter(row.level, blast);
        check(blast.equals(List.of(ordinary)), "Actual explosion guard still removes broken and intact track cells only");
    }

    private static void exactVsEntry() {
        Row vs = new Row(WheelKind.TRACK_LIGHT, 5, true);
        BlockPos p = vs.target();
        Vec3 local = new Vec3(p.getX() + 1, p.getY() + 0.02, p.getZ() + 0.73);
        BreadRpgBlockBreak.apply(vs.level, hit(p, local.add(VsPhysics.offset)), new Vec3(-1, 0, 0), true);
        int[] actual = vs.save().getIntArray("TrackPlateDmg");
        Row expected = new Row(WheelKind.TRACK_LIGHT, 5, false);
        Vec3 expectedLocal = local.add(-1000, 0, 0);
        TrackArmor.heat(expected.level, expected.target(), expectedLocal);
        int[] direct = expected.save().getIntArray("TrackPlateDmg");
        check(Arrays.equals(actual, direct), "RPG VS impact damages the same actual plate as native local hit");
        Row center = new Row(WheelKind.TRACK_LIGHT, 5, false);
        TrackArmor.heat(center.level, center.target());
        check(!Arrays.equals(direct, center.save().getIntArray("TrackPlateDmg")), "Test point distinguishes correct entry from fallback center");
    }

    public static void main(String[] args) {
        for (WheelKind kind : new WheelKind[]{WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY}) {
            for (boolean heat : new boolean[]{true, false}) {
                scenario("direct_" + kind + "_" + (heat ? "HEAT" : "HE"), () -> direct(kind, heat));
                scenario("native_unwind_throw_" + kind + "_" + (heat ? "HEAT" : "HE"), () -> throwAfterMotion(kind, heat));
            }
        }
        scenario("direct_high_resistance_HEAT", () -> highResistance(true));
        scenario("direct_high_resistance_HE", () -> highResistance(false));
        scenario("HE_splash_track_immunity", RpgTrackChecks::splash);
        scenario("HEAT_selected_track_penetration", RpgTrackChecks::penetration);
        scenario("infantry_single_hull_debit", RpgTrackChecks::infantryBreach);
        scenario("ERA_stops_before_track", () -> armorStops(true));
        scenario("cage_stops_before_track", () -> armorStops(false));
        scenario("surface_protected_track", RpgTrackChecks::protectedTrack);
        scenario("ordinary_budget_airburst_fake_level", RpgTrackChecks::ordinary);
        scenario("critical_hit_hook_selected_cells_only", RpgTrackChecks::coreHookSelection);
        scenario("missing_track_entity_protected", RpgTrackChecks::missingEntity);
        scenario("giant_native_master_HEAT", () -> giant(true));
        scenario("giant_native_master_HE", () -> giant(false));
        scenario("legacy_native_heat_unchanged", RpgTrackChecks::legacyHeat);
        scenario("CBC_second_hit_and_explosion_unchanged", RpgTrackChecks::cbcAndExplosion);
        scenario("VS_exact_native_plate_entry", RpgTrackChecks::exactVsEntry);
        System.out.println("RESULT scenarios=" + scenarios + " assertions=" + assertions + " failures=" + failures);
        if (failures > 0) throw new AssertionError(failures + " scenarios failed");
    }
}
