package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.bread.block.Lmur305RackBlock;
import com.yourname.radaraddon.bread.block.RackBlock;
import com.yourname.radaraddon.bread.cannon.MountReload;
import com.yourname.radaraddon.bread.cannon.MountableWeaponRack;
import com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.eo.net.EoTvIntentPacket;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/** Integrated-server checks only. Packaged into the isolated TK-017 copy, never the mod. */
public final class LmurWorld {
    public final BlockPos origin, single, quad, orange, cyan, pod;
    public final long loadedAt;

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("LMUR305 " + message);
    }

    private static void put(ServerLevel level, BlockPos p, Block block) {
        check(level.hasChunkAt(p) && level.isEmptyBlock(p), "test space unavailable " + p);
        check(level.setBlock(p, block.defaultBlockState(), 2), "setBlock " + p);
    }

    private static void target(ServerLevel level, BlockPos p, Block paint, boolean diagonal) {
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                boolean ink = diagonal ? Math.abs(x) == Math.abs(y) : x == 0 || y == 0;
                put(level, p.offset(x, y, 0), ink ? paint : Blocks.WHITE_CONCRETE);
            }
        }
        put(level, p.below(2), Blocks.DEEPSLATE_TILES);
        for (int x = -2; x <= 2; x++) for (int z = -1; z <= 1; z++)
            put(level, p.offset(x, -3, z), Blocks.SMOOTH_STONE);
    }

    public LmurWorld(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!player.isSpectator()) check(player.setGameMode(GameType.SPECTATOR), "spectator");
        origin = player.blockPosition().above(24);
        single = origin.north(5);
        quad = origin.south(5);
        pod = origin.offset(1, 3, 2);
        orange = origin.offset(-4, -4, -21);
        cyan = origin.offset(5, -4, -21);
        // Neutral background catches ordinary face shading in the sky-lit display area.
        for (int z = -13; z <= 13; z++) for (int y = -3; y <= 3; y++)
            put(level, origin.offset(-5, y, z), Blocks.GRAY_CONCRETE);
        target(level, orange, Blocks.ORANGE_CONCRETE, true);
        target(level, cyan, Blocks.CYAN_CONCRETE, false);
        put(level, origin, MianbaosModernwarfareModBlocks.RACK.get());
        put(level, single, MianbaosModernwarfareModBlocks.RACK.get());
        put(level, quad, MianbaosModernwarfareModBlocks.MIXEDRACK.get());
        put(level, pod, RadarAddonMod.LASER_TARGETING_POD_BLOCK.get());
        load(level, single, 1);
        load(level, quad, 4);
        loadedAt = level.getGameTime();
        check(!MunitionLoad.canFire(level, single) && !MunitionLoad.canFire(level, quad), "arming bypass");
        readPylons(level);
        System.out.println("LMUR305_LOAD PASS simulated+actual single=1 quad=4 full_rejected arming");
    }

    private static void load(ServerLevel level, BlockPos rack, int quantity) {
        ItemStack item = new ItemStack(MianbaosModernwarfareModItems.LMUR_305.get());
        for (int i = 1; i <= quantity; i++) {
            var before = level.getBlockState(rack);
            check(MountReload.insertWorldBlock(level, rack, item.copy(), true).isEmpty()
                    && before == level.getBlockState(rack), "simulated insert " + i);
            check(MountReload.insertWorldBlock(level, rack, item.copy(), false).isEmpty(), "insert " + i);
            var state = level.getBlockState(rack);
            check(state.is(quantity == 1 ? MianbaosModernwarfareModBlocks.LMUR_305_RACK.get()
                    : MianbaosModernwarfareModBlocks.LMUR_305_QUAD_RACK.get())
                    && Lmur305RackBlock.rounds(state) == i && state.getValue(RackBlock.FACING) == Direction.NORTH,
                    "wrong loaded state " + state);
        }
        check(!MountReload.insertWorldBlock(level, rack, item.copy(), false).isEmpty(), "overflow accepted");
        var state = level.getBlockState(rack);
        for (int left = quantity - 1; left >= 0; left--) {
            state = MountableWeaponRack.nextAfterFire(state);
            check(state.getValue(RackBlock.FACING) == Direction.NORTH, "lost facing with " + left + " remaining");
            if (left == 0) {
                check(state.is(quantity == 1 ? MianbaosModernwarfareModBlocks.RACK.get()
                        : MianbaosModernwarfareModBlocks.MIXEDRACK.get()), "empty rack type");
            } else {
                check(state.is(MianbaosModernwarfareModBlocks.LMUR_305_QUAD_RACK.get())
                        && Lmur305RackBlock.rounds(state) == left, "remaining " + left);
            }
        }
    }

    public List<AirbornePylonSnap> readPylons(ServerLevel level) {
        var rows = AirbornePylonSnap.fromScan(level, List.of(
                LaserPodRackScan.classify(level, level.getBlockState(single), single, level.getBlockEntity(single)),
                LaserPodRackScan.classify(level, level.getBlockState(quad), quad, level.getBlockEntity(quad))));
        check(rows.size() == 2 && rows.get(0).kind() == 85 && rows.get(0).count() == 1 && rows.get(0).loaded()
                && rows.get(1).kind() == 86 && rows.get(1).count() == 4 && rows.get(1).loaded(), "pylon snapshot");
        return List.copyOf(rows);
    }

    public static Vec3 point(BlockPos board) {
        return Vec3.atCenterOf(board).add(0, 0, .499);
    }

    /** Select a real station slot. Its normal server ticker produces the client HUD state. */
    public void select(ServerPlayer player, boolean second) {
        ServerLevel level = player.serverLevel();
        var device = (LaserTargetingPodBlockEntity)level.getBlockEntity(pod);
        check(device != null && device.setUser(player.getUUID()) && device.eoCanUse(player), "pod operator");
        var rack = second ? quad : single;
        var mode = second ? WeaponSeekerMode.TV : WeaponSeekerMode.INFRARED;
        if (second) OpticalWeaponService.configure(level, rack, mode); // Single checks the native default.
        check(OpticalWeaponService.mode(level, rack) == mode, "rack preset");
        LaserPodRackScan.invalidateCacheNear(pod);
        device.refreshRackCache();
        for (int i = 0; i < LaserPodRackScan.FCR_MAX_SLOTS; i++) {
            device.setSelectedRackSlot(i);
            if (rack.equals(device.eoSelectedRack())) break;
            if (device.getSelectedRackSlot() != i) break;
        }
        check(rack.equals(device.eoSelectedRack()), "pod scan did not contain " + rack);
        device.eoSlewToward(point(second ? cyan : orange).subtract(device.eoOrigin()), 180);
        device.syncRacksToUser();
        System.out.println("LMUR305_SELECT PASS rack=" + rack + " mode=" + mode);
    }

    private static void bound(Entity entity, WeaponLaunchContext expected) {
        check(entity instanceof Lmur305TvguidedtansheEntity && entity.isAlive()
                && com.yourname.radaraddon.BreadMissileVsSafety.isMunition(entity)
                && expected.equals(OpticalWeaponService.flightContext(entity))
                && expected.equals(WeaponLaunchContext.load(
                entity.getPersistentData().getCompound(OpticalWeaponService.NBT_CONTEXT))), "missing EO contract");
    }

    private static void manual(ServerPlayer player, Entity entity) {
        UUID id = entity.getUUID(), session = UUID.randomUUID();
        Vec3 first = new Vec3(0, 0, -1), next = new Vec3(0, 1, 0);
        EoTvSessions.handle(player, new EoTvIntentPacket(id, session, 0, true, false, first));
        var state = OpticalWeaponService.state(entity);
        check(first.equals(state.manualDirection), "initial TV intent");
        EoTvSessions.handle(player, new EoTvIntentPacket(id, session, 0, false, false, next));
        check(first.equals(state.manualDirection), "replayed TV sequence");
        EoTvSessions.handle(player, new EoTvIntentPacket(id, UUID.randomUUID(), 1, false, false, next));
        check(first.equals(state.manualDirection), "wrong TV nonce");
        EoTvSessions.handle(player, new EoTvIntentPacket(id, session, 1, false, false, next));
        check(next.equals(state.manualDirection), "new TV sequence");
        EoTvSessions.handle(player, new EoTvIntentPacket(id, session, 2, false, true, Vec3.ZERO));
        EoTvSessions.handle(player, new EoTvIntentPacket(id, session, 3, true, false, first));
        check(next.equals(state.manualDirection), "retired TV session");
    }

    /** End the local test entities in the same tick, before either can reach the display. */
    public void release(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        check(now - loadedAt >= MunitionLoad.RACK_ARM_TICKS && MunitionLoad.canFire(level, quad)
                && MunitionLoad.canFire(level, single), "arming did not finish");
        var before = level.getBlockState(quad);
        check(!LaserPodRackScan.fire(level, quad) && before == level.getBlockState(quad), "unauthorized release");
        var invalid = new WeaponLaunchContext(player.getUUID(), origin, WeaponSeekerMode.INFRARED,
                null, null, Vec3.ZERO, now, null, 1688, 1);
        check(OpticalWeaponService.fire(level, quad, invalid) == null && before == level.getBlockState(quad),
                "unobserved IR consumed a round");
        System.out.println("LMUR305_REJECT PASS unauthorized and invalid IR left count=4");

        try { releaseTv(player, level, now); }
        catch (RuntimeException ex) {
            System.err.println("LMUR305_FAIL TV " + ex);
            ex.printStackTrace();
            try { releaseIr(player, level, now); }
            catch (RuntimeException other) { ex.addSuppressed(other); }
            throw ex;
        }
        releaseIr(player, level, now);
    }

    private void releaseTv(ServerPlayer player, ServerLevel level, long now) {
        var tv = new WeaponLaunchContext(player.getUUID(), origin, WeaponSeekerMode.TV,
                null, null, Vec3.ZERO, now, null, 1688, 1);
        Entity missile = OpticalWeaponService.fire(level, quad, tv);
        try {
            bound(missile, tv);
            var after = level.getBlockState(quad);
            check(after.is(MianbaosModernwarfareModBlocks.LMUR_305_QUAD_RACK.get())
                    && Lmur305RackBlock.rounds(after) == 3 && after.getValue(RackBlock.FACING) == Direction.NORTH,
                    "quad did not decrement to 3");
            manual(player, missile);
            System.out.println("LMUR305_TV PASS 4->3 TV bound, nonce, sequence and retired session checked");
        } finally {
            if (missile != null) missile.discard();
        }

    }

    private void releaseIr(ServerPlayer player, ServerLevel level, long now) {
        var aim = OpticalTargetRef.world(level.dimension().location(), point(orange));
        var observation = OpticalVisibilityService.observe(level, OpticalWeaponService.rackOrigin(level, single),
                aim, OpticalChannel.THERMAL, 0);
        check(OpticalTrack.usable(observation, now), "IR target " + observation.visibility());
        var ir = new WeaponLaunchContext(player.getUUID(), origin, WeaponSeekerMode.INFRARED,
                observation.target(), observation.position(), observation.velocity(), observation.tick(), null, 1688, 1);
        Entity shot = OpticalWeaponService.fire(level, single, ir);
        try {
            bound(shot, ir);
            check(level.getBlockState(single).is(MianbaosModernwarfareModBlocks.RACK.get()), "single not empty");
            check(!OpticalWeaponService.steerTelevision(shot, player.getUUID(), new Vec3(1, 0, 0)), "IR steered by TV");
            System.out.println("LMUR305_IR PASS observed, 1->0 IR bound, TV rejected");
        } finally {
            if (shot != null) shot.discard();
        }
    }
}
