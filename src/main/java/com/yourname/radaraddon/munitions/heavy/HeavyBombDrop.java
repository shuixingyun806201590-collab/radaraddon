package com.yourname.radaraddon.munitions.heavy;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;

/**
 * Rack release, as EarthpenetratorBombrackgoProcedure: spawn at the bomb's own place under the rack (so it does not jump),
 * shipyard to world through RackVsLaunch, carry the rack's PGM target, then put the empty rack back.
 * No hard reference to EarthPenetratorOps here (neighborChanged path; see that procedure's note).
 */
public final class HeavyBombDrop {
    private HeavyBombDrop() {}

    public static void execute(Level world, BlockPos rackPos, HeavyBombType type) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world,rackPos)) return;
        if (!(world instanceof ServerLevel level) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        // Bomb centre in rack-local blocks: along the facing by the mount offset, (9/16 - height) above the block floor.
        RackLaunchSpawn launch = RackVsLaunch.resolve(level, rackPos.getX(), rackPos.getY(), rackPos.getZ(),
                type.rackMid, 9.0 / 16.0 - type.rackHeight, RackVsLaunch.pitchBiasAt(level, rackPos.getX(), rackPos.getY(), rackPos.getZ()));
        level.playSound(null, rackPos, SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF, SoundSource.BLOCKS, 5, 0.5F);
        BlockEntity be = level.getBlockEntity(rackPos);
        CompoundTag pd = be != null ? be.getPersistentData() : null;
        HeavyBombEntity bomb = create(level, rackPos, type, pd, launch);
        if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(level,rackPos,bomb)) return;
        emptyRack(level, rackPos, pd);
    }

    /** Same actual bomb and initialization for world racks and carried racks; the caller commits its own inventory. */
    public static HeavyBombEntity create(ServerLevel level, BlockPos rackPos, HeavyBombType type, CompoundTag pd, RackLaunchSpawn launch) {
        HeavyBombEntity bomb = new HeavyBombEntity(HeavyBombRegistry.BOMB.get(), level);
        bomb.setKind(type);
        bomb.setBaseDamage(20);
        bomb.setSilent(true);
        bomb.setPos(launch.x(), launch.y(), launch.z());
        CompoundTag nbt = bomb.getPersistentData();
        nbt.putFloat("radaraddon_ep_budget", type.ironLayers);
        if (type.guided) {
            nbt.putBoolean("坐标模式", pd != null && pd.getBoolean("坐标模式"));
            nbt.putDouble("target_x", pd != null && pd.contains("target_x") ? pd.getDouble("target_x") : -1);
            nbt.putDouble("target_y", pd != null && pd.contains("target_y") ? pd.getDouble("target_y") : -1);
            nbt.putDouble("target_z", pd != null && pd.contains("target_z") ? pd.getDouble("target_z") : -1);
        }
        RackVsLaunch.tagBombDrop(bomb, level, rackPos, launch);
        if (type.glide()) UmpkFlight.prepare(bomb, pd);
        return bomb;
    }

    /** Back to radaraddon:rack with the same facing. The plain rack has no BE, so the merge below is a no-op; the wrench tune survives
     *  anyway (RackTune keeps it in RackTuneStorage by position). */
    static void emptyRack(Level level, BlockPos pos, CompoundTag forgeData) {
        BlockState from = level.getBlockState(pos);
        BlockState to = MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState();
        for (Map.Entry<Property<?>, Comparable<?>> e : from.getValues().entrySet()) to = copy(to, e.getKey().getName(), e.getValue());
        CompoundTag keep = forgeData == null ? null : forgeData.copy();
        level.setBlock(pos, to, 3);
        BlockEntity be = level.getBlockEntity(pos);
        if (be != null && keep != null) {
            be.getPersistentData().merge(keep);
            be.setChanged();
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static BlockState copy(BlockState to, String name, Comparable<?> value) {
        Property p = to.getBlock().getStateDefinition().getProperty(name);
        if (p == null) return to;
        try {
            return to.setValue(p, (Comparable) value);
        } catch (Exception ignored) {
            return to;
        }
    }
}
