package com.yourname.radaraddon.munitions.kg;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.aam.RackTune;
import com.yourname.radaraddon.bread.cannon.MountableWeaponRack;
import com.yourname.radaraddon.bread.cannon.RackStateSwap;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * KG bomb rack logic, hooked into the existing rack paths (LaserPodRackScan.fire, RackMunitionLaunch, RackLoadMap,
 * MountableWeaponRack, NordenRackGeometry). The single pylon drops exactly like the bread general bomb rack
 * (BombrackgoProcedure: resolveBombDrop spawn, McreatorArrow 20/5, tagBombDrop); the bay spawns each round at its
 * drawn centre (as the heavy racks do) through the same tagBombDrop. Top-level class (project rule).
 */
public final class KgDrop {
    private KgDrop() {}

    /** Bay slot s = 2 * tier + lane, released in order 0..5 (lower tier first, lane 0 then lane 1). */
    public static final double[] SLOT_Y = {0.64, 0.64, 2.29, 2.29, 3.94, 3.94};
    /** Art Z of each lane (walls at +/-1.85); lane 0 is -Z. */
    public static final double LANE_Z = 0.70;

    /** First loaded slot for an AMMO count: the remaining rounds are the upper slots. */
    public static int firstLoaded(int ammo) {
        return KgBayBlock.CAPACITY - Math.max(0, Math.min(KgBayBlock.CAPACITY, ammo));
    }

    public static boolean handles(Block b) {
        return b instanceof KgLoadedRackBlock || b instanceof KgBayBlock;
    }

    /** Rack fire from any path (redstone, FCR, bombsight, AI). */
    public static boolean fire(Level level, BlockPos pos) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(level,pos)) return false;
        if (!(level instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(sl) || !sl.hasChunkAt(pos)) return false;
        BlockState state = sl.getBlockState(pos);
        if (state.getBlock() instanceof KgLoadedRackBlock rack) return dropSingle(sl, pos, state, rack.type);
        if (state.getBlock() instanceof KgBayBlock bay) return dropBay(sl, pos, state, state.getValue(KgBayBlock.BOMB_TYPE));
        return false;
    }

    private static boolean dropSingle(ServerLevel sl, BlockPos pos, BlockState state, KgBombType type) {
        RackLaunchSpawn launch = RackVsLaunch.resolveBombDrop(sl, pos.getX(), pos.getY(), pos.getZ());
        Projectile bomb = McreatorArrow.of(KgBombRegistry.create(type, sl), 20, 5);
        bomb.setPos(launch.x(), launch.y(), launch.z());
        RackVsLaunch.tagBombDrop(bomb, sl, pos, launch);
        if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(sl,pos,bomb)) return false;
        // Entity-join callbacks may already have changed the rack; never erase a newer block.
        if (sl.getBlockState(pos).equals(state)) {
            RackStateSwap.setKeepingData(sl, pos, MountableWeaponRack.copyFacing(state, KgBombRegistry.RACK.get().defaultBlockState()));
        }
        sl.playSound(null, pos, SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF, SoundSource.BLOCKS, 5, 0.6f);
        com.yourname.radaraddon.campaign.DispatchAir.released(sl, bomb, type, false);
        return true;
    }

    private static boolean dropBay(ServerLevel sl, BlockPos pos, BlockState state, KgBombType type) {
        int ammo = state.getValue(KgBayBlock.AMMO);
        if (ammo <= 0 || !KgBayStructure.ensure(sl, pos, state)) return false;
        if (!(sl.getBlockEntity(pos) instanceof KgBayBlockEntity be) || be.broken || sl.getGameTime() < be.nextFireTick) return false;
        RackLaunchSpawn launch = baySpawn(sl, pos, state, firstLoaded(ammo));
        Projectile bomb = McreatorArrow.of(KgBombRegistry.create(type, sl), 20, 5);
        bomb.setPos(launch.x(), launch.y(), launch.z());
        RackVsLaunch.tagBombDrop(bomb, sl, pos, launch);
        if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(sl,pos,bomb)) return false;
        be.nextFireTick = sl.getGameTime() + 20; // allow the released rail to retract before the next slot
        if (sl.getBlockState(pos).equals(state)) sl.setBlock(pos, state.setValue(KgBayBlock.AMMO, ammo - 1), 3);
        sl.playSound(null, pos, SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF, SoundSource.BLOCKS, 5, 0.6f);
        com.yourname.radaraddon.campaign.DispatchAir.released(sl, bomb, type, true);
        return true;
    }

    /**
     * Spawn of bay slot s: the drawn bomb centre (KgBayRenderer: anchor centre, facing yaw, +1.5 right / +2.5 back, art
     * frame turned so art -X is the facing). Direction = facing plus the rack's tuned pitch, as resolveBombDrop.
     */
    public static RackLaunchSpawn baySpawn(LevelAccessor world, BlockPos pos, BlockState state, int slot) {
        int s = Math.max(0, Math.min(KgBayBlock.CAPACITY - 1, slot));
        Direction face = state.getValue(KgBayBlock.FACING);
        Direction right = face.getClockWise(), back = face.getOpposite();
        double artZ = (s % 2 == 0 ? -1 : 1) * LANE_Z;
        double r = 1.5 - artZ, b = 2.5;
        Vec3 local = new Vec3(pos.getX() + 0.5 + right.getStepX() * r + back.getStepX() * b, pos.getY() + SLOT_Y[s] + state.getValue(KgBayBlock.BOMB_TYPE).bayLift(),
                pos.getZ() + 0.5 + right.getStepZ() * r + back.getStepZ() * b);
        double pitch = AamRackSettings.pitchBiasFromDeg(RackTune.read(world, pos).pitchDeg());
        Vec3 dir = new Vec3(face.getStepX(), pitch, face.getStepZ());
        if (world instanceof Level level) {
            Object ship = VsPhysics.shipAt(level, pos);
            if (ship != null) {
                Vec3 w = VsPhysics.pointToWorld(ship, local, false);
                Vec3 d = VsPhysics.directionToWorld(ship, dir, false);
                if (w != null) local = w;
                if (d != null && d.lengthSqr() > 1e-10) dir = d;
            }
        }
        dir = dir.normalize();
        return new RackLaunchSpawn(local.x, local.y, local.z, dir.x, dir.y, dir.z);
    }

    /**
     * NB-1 / CCIP: a bay still retracting its last round's rail ({@link #dropBay} refuses until nextFireTick, 20 ticks after
     * a release). The bombsight waits instead of ending its stick; the CCIP says WAIT. Existing block entity only.
     */
    public static boolean cycling(Level level, BlockPos pos) {
        if (level == null || pos == null || !(level.getBlockState(pos).getBlock() instanceof KgBayBlock)) return false;
        return com.yourname.radaraddon.world.ExistingBlockEntities.get(level, pos) instanceof KgBayBlockEntity be
                && level.getGameTime() < be.nextFireTick;
    }

    /** NB-1 / CCIP: where the next round of this rack is born (null = not a KG rack). */
    @Nullable
    public static RackLaunchSpawn nextSpawn(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof KgBayBlock) return baySpawn(level, pos, state, firstLoaded(state.getValue(KgBayBlock.AMMO)));
        if (state.getBlock() instanceof KgLoadedRackBlock) return RackVsLaunch.resolveBombDropQuiet(level, pos.getX(), pos.getY(), pos.getZ());
        return null;
    }

    /** RackMunitionLaunch (rack on a Create contraption): the KG bomb instead of the bread one for kind 23. */
    @Nullable
    public static AbstractArrow arrowFor(ServerLevel sl, BlockState state) {
        if (state.getBlock() instanceof KgLoadedRackBlock rack) return KgBombRegistry.create(rack.type, sl);
        if (state.getBlock() instanceof KgBayBlock bay) return KgBombRegistry.create(state.getValue(KgBayBlock.BOMB_TYPE), sl);
        return null;
    }

    /** MountableWeaponRack.nextAfterFire: loaded pylon -> empty pylon, bay -> one round fewer (null = not a KG rack). */
    @Nullable
    public static BlockState nextAfterFire(BlockState current) {
        if (current.getBlock() instanceof KgLoadedRackBlock) return MountableWeaponRack.copyFacing(current, KgBombRegistry.RACK.get().defaultBlockState());
        if (current.getBlock() instanceof KgBayBlock) return current.setValue(KgBayBlock.AMMO, Math.max(0, current.getValue(KgBayBlock.AMMO) - 1));
        return null;
    }

    /** RackLoadMap.nextLoaded: KG bomb onto the empty pylon or into a bay of the same mark (null = not handled here). */
    @Nullable
    public static BlockState nextLoaded(BlockState current, ItemStack stack) {
        KgBombType type = KgBombRegistry.itemType(stack.getItem());
        if (type == null) return null;
        Block b = current.getBlock();
        if (b instanceof KgBayBlock bay) {
            int n = current.getValue(KgBayBlock.AMMO);
            return (n == 0 || current.getValue(KgBayBlock.BOMB_TYPE) == type) && n < KgBayBlock.CAPACITY
                    ? current.setValue(KgBayBlock.BOMB_TYPE, type).setValue(KgBayBlock.AMMO, n + 1) : null;
        }
        if (b instanceof KgRackBlock && !(b instanceof KgLoadedRackBlock)) {
            return MountableWeaponRack.copyFacing(current, KgBombRegistry.LOADED.get(type).get().defaultBlockState());
        }
        return null;
    }

    /** Entity type of the round a rack holds (tests / tooling). */
    @Nullable
    public static EntityType<?> roundType(BlockState state) {
        if (state.getBlock() instanceof KgLoadedRackBlock rack) return KgBombRegistry.entityType(rack.type);
        if (state.getBlock() instanceof KgBayBlock bay) return KgBombRegistry.entityType(state.getValue(KgBayBlock.BOMB_TYPE));
        return null;
    }
}
