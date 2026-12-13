package com.yourname.radaraddon.bread.hardkill;

import com.yourname.radaraddon.ai.ground.secondary.GroundTankAps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.contraption.weapon.*;
import com.yourname.radaraddon.energy.RadarFeBuffer;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Tests deserialization order, actual inventory authority and cheap off-state ticks. */
public final class ApsStateChecks {
    static int checks, scenarios;
    static final BreadApsContraptionDevice DEVICE = new BreadApsContraptionDevice();
    static void check(boolean value, String why) { checks++; if (!value) throw new AssertionError(why); }
    static void scenario(String name, Runnable action) {
        GroundTankAps.stopped(null); ContraptionWeapons.bound.clear(); ContraptionWeapons.scope = null;
        ContraptionWeapons.stateWrites = 0; BreadApsEngage.ticks = 0; VsPhysics.ship = null;
        action.run(); scenarios++; System.out.println("PASS " + name);
    }
    static CompoundTag tag(int rounds) {
        CompoundTag t = new CompoundTag();
        t.data.put("Items", new ItemStack(MianbaosModernwarfareModItems.AP_SAMMO.get(), rounds));
        t.putInt("aps_fe", 9876); t.putInt("aps_cd", 7); t.putInt("aps_sig", 4);
        t.putFloat("aps_yaw", 35); t.putFloat("aps_yaw_t", 70);
        return t;
    }
    static final class Rig {
        final ServerLevel level = new ServerLevel();
        final BlockPos pos = new BlockPos(30000000, 70, 30000000);
        final BreadApsLauncherBlock launcher;
        final BreadApsBlockEntity be;
        Rig(BreadApsColor color, int cap, int shown) {
            launcher = new BreadApsLauncherBlock(color, cap, BreadApsKind.ROTATING);
            be = new BreadApsBlockEntity(launcher.type, pos, launcher.defaultBlockState().setValue(launcher.roundsProperty(), shown));
            be.setLevel(level); level.bes.put(pos, be); level.states.put(pos, be.getBlockState());
        }
        int shown() { return level.states.get(pos).getValue(launcher.roundsProperty()); }
        void tick() {
            var ticker = launcher.getTicker(level, be.getBlockState(), launcher.type);
            if (ticker != null) ticker.tick(level, pos, be.getBlockState(), be);
            level.time++;
        }
    }
    public static void main(String[] args) {
        scenario("real FE load does not dirty inventory as a side effect", () -> {
            int[] dirty = {0}; RadarFeBuffer energy = new RadarFeBuffer(40000, 4000, 40000, () -> dirty[0]++);
            energy.setStored(9876); check(energy.getEnergyStored() == 9876 && dirty[0] == 0, "actual setStored is silent");
            energy.receiveEnergy(1, false); check(dirty[0] == 1, "actual receiveEnergy notifies only actual writes");
        });
        scenario("VMOD register-onLoad then delayed Items load across six launchers", () -> {
            for (BreadApsColor color : BreadApsColor.values()) for (int cap : new int[]{2,4,2}) for (int n = 0; n <= cap; n++) {
                Rig r = new Rig(color, cap, cap); r.be.onLoad(); r.tick();
                check(r.shown() == 0, "pre-NBT empty BE may temporarily mirror empty slot");
                int writes = r.level.writes; r.be.load(tag(n));
                check(r.level.writes == writes, "deserializing never mutates world before final ownership");
                check(r.be.rounds() == n, "delayed Items load survives"); r.tick();
                check(r.shown() == n, "post-NBT next tick repairs appearance count");
                check(r.be.energy() == 9876 && r.be.cooldown() == 7 && r.be.signal() == 4, "display sync preserves energy/cooldown/redstone");
                check(r.be.headYaw() == 35 && r.be.targetYaw() == 70, "display sync preserves head NBT");
                check(BreadApsEngage.ticks == 0, "off reconciliation never enters intercept/power scan");
                CompoundTag saved = r.be.saveWithFullMetadata(); BreadApsBlockEntity copy = new BreadApsBlockEntity(r.launcher.type, r.pos, r.be.getBlockState());
                copy.load(saved); check(copy.rounds() == n && copy.energy() == 9876 && copy.cooldown() == 7, "real APS save/load round trip keeps exact ammo/resources");
            }
        });
        scenario("load before world attachment and client packet/state correction", () -> {
            Rig r = new Rig(BreadApsColor.GREEN, 4, 0); r.be.setLevel(null); r.be.load(tag(3));
            r.be.setLevel(r.level); r.be.onLoad(); r.tick(); check(r.shown() == 3, "ordinary chunk load also reconciles");
            r.level.setBlock(r.pos, r.be.getBlockState().setValue(r.launcher.roundsProperty(), 0), 2); r.tick();
            check(r.shown() == 3, "stale subsequent state cannot permanently erase loaded model");
            r.be.load(tag(1)); r.tick(); check(r.shown() == 1, "command/second NBT replacement handled without onLoad or dirty callback");
            Level client = new Level(); client.client = true; BreadApsBlockEntity cb = new BreadApsBlockEntity(r.launcher.type, r.pos, r.be.getBlockState());
            cb.setLevel(client); cb.onDataPacket(null, r.be.getUpdatePacket());
            check(cb.rounds() == 1 && client.writes == 0, "client NBT matches repaired property without server writes");
            check(r.launcher.getTicker(client, cb.getBlockState(), r.launcher.type) == null, "off client does not get an idle animation ticker");
        });
        scenario("missing container NBT never creates ammo from a full-looking palette", () -> {
            Rig r = new Rig(BreadApsColor.SAND, 2, 2); r.be.onLoad(); r.be.load(new CompoundTag()); r.tick();
            check(r.shown() == 0 && r.be.rounds() == 0, "VMOD container opt-out remains truly empty");
            check(r.be.energy() == 0 && r.be.cooldown() == 0, "missing data is not invented");
        });
        scenario("captured off launcher reconciles late NBT without world-local writes", () -> {
            ServerLevel level = new ServerLevel(); BreadApsLauncherBlock launcher = new BreadApsLauncherBlock(BreadApsColor.GREEN, 4, BreadApsKind.ROTATING);
            BlockPos local = new BlockPos(2,1,3), anchor = new BlockPos(30000000,70,30000000);
            BreadApsBlockEntity be = new BreadApsBlockEntity(launcher.type, local, launcher.defaultBlockState());
            WeaponMount root = new WeaponMount(level, anchor, local, Vec3.ZERO); root.put(local, be);
            WeaponMount m = ContraptionWeapons.byBE(be); be.load(tag(3)); DEVICE.tick(m);
            check(m.state().getValue(launcher.roundsProperty()) == 3 && be.rounds() == 3, "captured off NBT reaches display");
            check(level.reads == 0 && level.writes == 0 && level.dirty == 0 && BreadApsEngage.ticks == 0, "no real-world coordinate or intercept/power work");
            int writes = ContraptionWeapons.stateWrites; for (int i=0;i<100;i++) DEVICE.tick(m);
            check(ContraptionWeapons.stateWrites == writes && level.reads == 0, "settled moving display remains idle");
        });
        scenario("settled world launcher adds no repeated scans or packets", () -> {
            Rig r = new Rig(BreadApsColor.GREEN, 4, 0); r.be.load(tag(2)); r.tick(); r.tick();
            int reads=r.level.reads, writes=r.level.writes, updates=r.level.updates;
            for (int i=0;i<100;i++) r.tick();
            check(r.level.reads==reads && r.level.writes==writes && r.level.updates==updates, "clean dirty flag does no world lookup/update");
            check(BreadApsEngage.ticks == 0 && r.be.cooldown() == 7 && r.be.energy() == 9876, "off cooldown and energy remain untouched");
        });
        scenario("detached old instance and fake world have no state write authority", () -> {
            Rig r = new Rig(BreadApsColor.GREEN, 2, 0); r.be.load(tag(2));
            BreadApsBlockEntity replacement = new BreadApsBlockEntity(r.launcher.type, r.pos, r.launcher.defaultBlockState());
            replacement.setLevel(r.level); r.level.bes.put(r.pos,replacement); r.be.syncRounds();
            check(r.shown() == 0 && r.level.writes == 0, "old pending instance cannot overwrite replacement");
            r.level.live=false; r.level.bes.put(r.pos,r.be); r.be.syncRounds();
            check(r.level.writes == 0, "fake level is refused");
        });
        scenario("AI virtual tubes remain lease-owned and never enter saved Items", () -> {
            Rig r = new Rig(BreadApsColor.GREEN, 4, 0); VsPhysics.ship=new Object();
            check(GroundTankAps.service(r.level,7,r.be,null,r.level.time), "real AI lease starts");
            check(r.shown()==4 && r.be.rounds()==0 && r.be.energy()==0, "virtual ready tubes preserve real empty inventory");
            r.be.setCooldown(7); r.tick(); check(r.shown()==0 && r.be.rounds()==0, "AI cooldown displays empty without touching Items");
            r.be.setCooldown(0); GroundTankAps.service(r.level,7,r.be,null,r.level.time); r.tick(); check(r.shown()==4,"virtual ready display recovers");
            CompoundTag saved=r.be.saveWithFullMetadata(); BlockState savedState=r.be.getBlockState(); GroundTankAps.stopped(null);
            Rig paste=new Rig(BreadApsColor.GREEN,4,4); paste.level.setBlock(paste.pos,paste.be.getBlockState().setValue(BreadApsLauncherBlock.POWERED,true),2);
            paste.be.onLoad(); paste.be.load(saved); paste.tick();
            check(!paste.be.getBlockState().getValue(BreadApsLauncherBlock.POWERED) && paste.shown()==0, "paste restores original player switch without a free AI lease");
            check(paste.be.rounds()==0 && paste.be.energy()==0 && savedState.getValue(BreadApsLauncherBlock.POWERED), "saved AI appearance never manufactures ammunition");
        });
        System.out.println("ApsStateChecks scenarios="+scenarios+" assertions="+checks+" failures=0");
    }
}
