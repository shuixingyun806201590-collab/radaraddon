package com.yourname.radaraddon.bread.hardkill;

import com.yourname.radaraddon.ai.ground.secondary.GroundTankAps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.campaign.CampaignGuardAps;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Real APS load, inventory, lease and interception paths; engine/VS/Create boundaries are explicit in check.py. */
public final class SealedApsChecks {
    private static int assertions, scenarios;
    private static final BreadApsContraptionDevice DEVICE = new BreadApsContraptionDevice();
    private static void check(boolean value, String why) { assertions++; if (!value) throw new AssertionError(why); }
    private static ItemStack ammo(int n) { return new ItemStack(MianbaosModernwarfareModItems.AP_SAMMO.get(), n); }
    private static void scenario(String name, Runnable run) {
        GroundTankAps.stopped(null); ContraptionWeapons.bound.clear(); ContraptionWeapons.dirty.clear();
        ContraptionWeapons.scope = null; BreadApsThreats.list.clear(); BreadApsThreats.kills = BreadApsThreats.scanned = 0;
        VsPhysics.ship = new Object(); VsPhysics.shipLoaded = true; CampaignGuardAps.remaining = -1; CampaignGuardAps.calls = 0;
        run.run(); scenarios++; System.out.println("PASS " + name);
    }
    private static final class Rig {
        final ServerLevel level = new ServerLevel();
        final BreadApsLauncherBlock launcher = new BreadApsLauncherBlock(BreadApsColor.GREEN, 4, BreadApsKind.ROTATING);
        final BlockPos local = new BlockPos(2, 1, 3);
        BreadApsBlockEntity be = new BreadApsBlockEntity(launcher.type, local, launcher.defaultBlockState());
        WeaponMount mount;
        Rig(int rounds, boolean sealed) {
            CompoundTag tag = new CompoundTag(); tag.data.put("Items", ammo(rounds));
            if (sealed) { tag.putBoolean("aps_sealed", true); tag.putInt("aps_sealed_remaining", rounds); }
            be.load(tag);
            WeaponMount root = new WeaponMount(level, new BlockPos(100, 40, 100), local, new Vec3(1000, 80, 2000));
            root.ship = VsPhysics.ship; root.put(local, be); mount = ContraptionWeapons.byBE(be);
            while (BreadApsPower.standbyTick(level.time, mount.original().asLong())) level.time++;
        }
        void service() { check(GroundTankAps.service(level, 7, be, mount, level.time), "exact own launcher receives lease"); }
        void tick() { level.time++; service(); DEVICE.tick(mount); }
        Entity incoming() {
            BreadApsThreats.list.clear(); Entity e = new Entity(); e.world = level;
            e.p = mount.point(Vec3.atCenterOf(mount.original())).add(8, 0, 0); e.v = new Vec3(-1, 0, 0);
            BreadApsThreats.list.add(e); return e;
        }
        void readyAgain() { BreadApsThreats.list.clear(); for (int i = 0; i < 11; i++) tick(); }
        int tubes() { return mount.state().getValue(launcher.roundsProperty()); }
        void rebind(CompoundTag tag) {
            BreadApsBlockEntity next = new BreadApsBlockEntity(launcher.type, local, mount.state());
            next.load(tag); mount.put(local, next); be = next; mount = ContraptionWeapons.byBE(next);
            mount.ship = VsPhysics.ship; be.onLoad(); level.runTasks(); service();
        }
    }
    private static void fifth() {
        Rig r = new Rig(4, true); r.service();
        for (int i = 0; i < 4; i++) { r.incoming(); r.tick(); r.readyAgain(); }
        Entity fifth = r.incoming(); r.tick();
        check(!fifth.removed, "fifth incoming round must survive the exhausted sealed APS");
        check(BreadApsThreats.kills == 4 && r.be.rounds() == 0 && r.tubes() == 0, "exactly four intercepts and zero physical/displayed rounds");
        check(r.be.energy() == 0 && r.mount.state().getValue(BreadApsLauncherBlock.POWERED), "no FE/redstone required and empty launcher stays powered");
        int scans = BreadApsThreats.scanned; for (int i = 0; i < 20; i++) r.tick();
        check(BreadApsThreats.scanned == scans, "empty sealed APS does no further threat scans");
    }
    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("limit")) { scenario("four-round native interception limit", SealedApsChecks::fifth); return; }
        scenario("four-round native interception limit", SealedApsChecks::fifth);
        scenario("real rounds displayed through native cooldown", () -> {
            Rig r = new Rig(4, true); r.service(); Entity e = r.incoming(); r.tick();
            check(e.removed && r.be.rounds() == 3 && r.tubes() == 3, "first intercept consumes and displays one real round");
            check(r.be.cooldown() == 10, "native ten-tick cooldown retained");
            Entity second = r.incoming(); r.tick(); check(!second.removed && r.be.rounds() == 3, "cooldown never spends another round");
            check(r.be.saveWithFullMetadata().getInt("aps_sealed_remaining") == 3, "saved budget follows actual shot");
        });
        scenario("friends and obstruction preserve finite ammunition", () -> {
            Rig r = new Rig(4, true); r.service(); Entity e = r.incoming(); e.friendly = true; r.tick();
            check(!e.removed && r.be.rounds() == 4 && r.level.clips == 0, "same native friendly filter");
            e.friendly = false; r.level.blocked = true; r.tick();
            check(!e.removed && r.be.rounds() == 4 && r.level.clips == 1, "same native obstacle filter");
        });
        scenario("captured save restore keeps remaining rounds", () -> {
            Rig r = new Rig(4, true); r.service(); r.incoming(); r.tick();
            CompoundTag tag = r.be.saveWithFullMetadata(); r.rebind(tag);
            check(r.be.sealedMagazine() && r.be.rounds() == 3 && r.tubes() == 3, "captured replacement keeps three, never initial four");
            for (int i = 0; i < 3; i++) { r.readyAgain(); r.incoming(); r.tick(); }
            r.rebind(r.be.saveWithFullMetadata()); r.readyAgain(); Entity e = r.incoming(); r.tick();
            check(!e.removed && r.be.rounds() == 0 && r.tubes() == 0, "spent structure remains spent after another reassembly");
            r.be.load(r.be.saveWithFullMetadata()); r.be.syncRoundsIfNeeded();
            check(r.be.rounds() == 0 && r.tubes() == 0, "late NBT reconciliation does not infer ammunition from old model");
        });
        scenario("manual creative hopper container and helper refills refused", () -> {
            Rig r = new Rig(4, true); r.service(); r.incoming(); r.tick(); GroundTankAps.release(r.be);
            check(!r.be.canPlaceItem(0, ammo(4)), "container insert rejected");
            for (Direction side : Direction.values()) check(!r.be.canPlaceItemThroughFace(0, ammo(4), side), "hopper side rejected " + side);
            r.be.addRounds(4); r.be.setItem(0, ammo(4)); r.be.setItems(NonNullList.withSize(1, ammo(4)));
            check(r.be.rounds() == 3, "direct fill helpers cannot increase physical rounds");
            for (boolean creative : new boolean[] {false, true}) {
                Player p = new Player(); p.abilities.instabuild = creative; p.held = ammo(4);
                DEVICE.interact(r.mount, p, InteractionHand.MAIN_HAND, Direction.UP);
                check(r.be.rounds() == 3 && p.held.getCount() == 4, "manual reload leaves both inventories unchanged");
                check(p.messages.get(0).contains("sealed_status"), "unreloadable status is explained");
            }
        });
        scenario("legacy sealing captures only existing stock and budgets only decrease", () -> {
            Rig r = new Rig(2, false); r.be.sealMagazine(); r.be.sealMagazine();
            check(r.be.sealedMagazine() && r.be.rounds() == 2, "legacy vehicle with two rounds receives no refill");
            r.be.capSealedRounds(4); check(r.be.rounds() == 2, "larger external budget cannot add rounds");
            r.be.capSealedRounds(1); check(r.be.rounds() == 1, "persisted lower vehicle budget caps a reconstructed launcher");
            r.be.sealMagazine(); r.be.capSealedRounds(4); check(r.be.rounds() == 1, "repeated control cannot reset budget");
            r.be.capSealedRounds(0); r.be.capSealedRounds(4); check(r.be.rounds() == 0, "zero is irreversible for this launcher");
            Rig empty = new Rig(0, false); empty.be.sealMagazine(); check(empty.be.rounds() == 0, "no NBT inventory means no invented ammunition");
        });
        scenario("invalid serialized budgets fail closed", () -> {
            Rig r = new Rig(4, true); CompoundTag tag = r.be.saveWithFullMetadata();
            tag.data.put("Items", ammo(64)); tag.putInt("aps_sealed_remaining", 2); r.be.load(tag);
            check(r.be.rounds() == 2 && r.be.getItems().get(0).getCount() == 2, "physical oversize inventory clamped to saved remaining");
            tag.putInt("aps_sealed_remaining", 99); r.be.load(tag); check(r.be.rounds() == 4, "configured capacity never exceeds four");
            tag.remove("aps_sealed_remaining"); r.be.load(tag); check(r.be.rounds() == 0, "missing remaining key cannot revive a sealed magazine");
            tag.putInt("aps_sealed_remaining", -10); r.be.load(tag); check(r.be.rounds() == 0, "negative budget remains empty");
        });
        scenario("same-tick campaign debit and replacement budget", () -> {
            CampaignGuardAps.remaining = 2; Rig r = new Rig(4, true); r.service();
            check(r.be.rounds() == 2, "saved vehicle budget caps fresh materialized fixture before firing");
            r.incoming(); r.tick();
            check(CampaignGuardAps.remaining == 1 && r.be.rounds() == 1, "native shot synchronously debits campaign budget");
            check(CampaignGuardAps.calls >= 3, "service and successful native shot both reconcile");
        });
        scenario("lease expiry restores switch without refilling finite magazine", () -> {
            Rig r = new Rig(4, true); r.service(); r.incoming(); r.tick(); r.level.time += 2; r.be.syncRounds();
            check(!r.mount.state().getValue(BreadApsLauncherBlock.POWERED) && r.be.rounds() == 3 && r.tubes() == 3, "expired lease restores old switch with current real stock");
            r.service(); check(r.be.rounds() == 3 && r.tubes() == 3, "new lease retains debit");
        });
        scenario("ordinary player APS and ordinary AI retain previous rules", () -> {
            Rig player = new Rig(0, false); player.be.setItem(0, ammo(2)); player.be.setEnergy(10000);
            ContraptionWeapons.run(player.mount, () -> ContraptionWeapons.setState(player.level, player.mount.original(), player.mount.state().setValue(BreadApsLauncherBlock.POWERED, true), 3));
            Entity e = player.incoming(); DEVICE.tick(player.mount);
            check(e.removed && player.be.rounds() == 1 && player.be.energy() == 8000, "ordinary player still pays one round and native FE");
            player.be.addRounds(1); check(player.be.rounds() == 2 && player.be.canPlaceItem(0, ammo(1)), "ordinary player reload remains enabled");
            BreadApsThreats.kills = 0; Rig ai = new Rig(0, false); ai.service();
            for (int i = 0; i < 5; i++) { ai.incoming(); ai.tick(); ai.readyAgain(); }
            check(BreadApsThreats.kills == 5 && ai.be.rounds() == 0 && ai.be.energy() == 0, "unrelated AI still uses existing virtual-ammo mode");
        });
        System.out.println("SealedApsChecks scenarios=" + scenarios + " assertions=" + assertions + " failures=0");
    }
}
