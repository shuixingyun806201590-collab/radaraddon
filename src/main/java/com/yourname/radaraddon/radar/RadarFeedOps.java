package com.yourname.radaraddon.radar;

import com.simibubi.create.AllInteractionBehaviours;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.RadarFeedBlock;
import com.yourname.radaraddon.block.RadarFeedMovingInteraction;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.block.entity.RadarFeedBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.jetbrains.annotations.Nullable;

/**
 * 馈源频率 / 方向图宽度。顶层工具类，禁止塞进 Screen 或 EventBus。
 */
public final class RadarFeedOps {

    public static final String NBT_GHZ = "FeedGhz";
    public static final String NBT_HPBW = "FeedHpbwDeg";
    public static final float DEFAULT_GHZ = 3.00f;
    public static final float DEFAULT_HPBW = 90f;
    public static final float MIN_GHZ = 0.30f;
    public static final float MAX_GHZ = 40.00f;
    public static final float MIN_HPBW = 40f;
    public static final float MAX_HPBW = 160f;
    public static final int TUNE_COOLDOWN = 60;

    private RadarFeedOps() {}

    public static void boot() {
        try {
            AllInteractionBehaviours.registerBehaviour(RadarAddonMod.RADAR_FEED_BLOCK.get(),
                    new RadarFeedMovingInteraction());
        } catch (Throwable ignored) {
        }
    }

    public static float clampGhz(float ghz) {
        return Mth.clamp(ghz, MIN_GHZ, MAX_GHZ);
    }

    public static float clampHpbw(float deg) {
        return Mth.clamp(deg, MIN_HPBW, MAX_HPBW);
    }

    public static void writeNbt(CompoundTag tag, float ghz, float hpbw) {
        if (tag == null) return;
        tag.putFloat(NBT_GHZ, clampGhz(ghz));
        tag.putFloat(NBT_HPBW, clampHpbw(hpbw));
    }

    public static float ghzOf(@Nullable CompoundTag tag) {
        if (tag == null || !tag.contains(NBT_GHZ)) return DEFAULT_GHZ;
        return clampGhz(tag.getFloat(NBT_GHZ));
    }

    public static float hpbwOf(@Nullable CompoundTag tag) {
        if (tag == null || !tag.contains(NBT_HPBW)) return DEFAULT_HPBW;
        return clampHpbw(tag.getFloat(NBT_HPBW));
    }

    public static float ghzOf(@Nullable BlockEntity be) {
        if (be instanceof RadarFeedBlockEntity feed) return feed.ghz();
        return DEFAULT_GHZ;
    }

    public static float hpbwOf(@Nullable BlockEntity be) {
        if (be instanceof RadarFeedBlockEntity feed) return feed.hpbw();
        return DEFAULT_HPBW;
    }

    public static boolean writeWorld(Level level, BlockPos pos, float ghz, float hpbw) {
        if (level == null || pos == null) return false;
        BlockEntity be = ExistingBlockEntities.get(level, pos);
        if (!(be instanceof RadarFeedBlockEntity feed)) return false;
        feed.setTune(ghz, hpbw);
        level.sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 3);
        return true;
    }

    public static boolean writeContraption(@Nullable AbstractContraptionEntity ace, @Nullable BlockPos local,
                                          float ghz, float hpbw) {
        if (ace == null || local == null) return false;
        Contraption c = ace.getContraption();
        if (c == null || c.getBlocks() == null) return false;
        StructureBlockInfo info = c.getBlocks().get(local);
        if (info == null || info.state() == null || !(info.state().getBlock() instanceof RadarFeedBlock)) {
            return false;
        }
        CompoundTag nbt = info.nbt() != null ? info.nbt().copy() : new CompoundTag();
        writeNbt(nbt, ghz, hpbw);
        c.getBlocks().put(local, new StructureBlockInfo(info.pos(), info.state(), nbt));
        return true;
    }

    @Nullable
    public static CompoundTag feedNbt(@Nullable AbstractContraptionEntity ace, @Nullable BlockPos local) {
        if (ace == null || local == null) return null;
        Contraption c = ace.getContraption();
        if (c == null || c.getBlocks() == null) return null;
        StructureBlockInfo info = c.getBlocks().get(local);
        return info != null ? info.nbt() : null;
    }

    @Nullable
    public static BlockPos controllerPos(@Nullable Entity entity) {
        if (entity == null) return null;
        for (String name : new String[]{"getControllerPos", "getControllerBlockPos"}) {
            try {
                java.lang.reflect.Method m = entity.getClass().getMethod(name);
                Object r = m.invoke(entity);
                if (r instanceof BlockPos bp) return bp;
            } catch (Throwable ignored) {}
        }
        try {
            java.lang.reflect.Field f = entity.getClass().getDeclaredField("controllerPos");
            f.setAccessible(true);
            Object r = f.get(entity);
            if (r instanceof BlockPos bp) return bp;
        } catch (Throwable ignored) {}
        return null;
    }

    public static void refreshAntenna(@Nullable Level level, @Nullable Entity entity) {
        BlockPos p = controllerPos(entity);
        if (level == null || p == null) return;
        BlockEntity be = ExistingBlockEntities.get(level, p);
        if (be instanceof RadarAntennaBlockEntity ant) {
            ant.refreshAperturePublic();
        }
    }

    public static RadarBand bandOfGhz(float ghz) {
        return RadarBand.fromGHz(ghz);
    }

    @Nullable
    public static RadarAntennaBlockEntity nearestAntenna(@Nullable Level level, @Nullable BlockPos feed) {
        if (level == null || feed == null) {
            return null;
        }
        RadarAntennaBlockEntity best = null;
        int bestD = Integer.MAX_VALUE;
        Direction face = Direction.NORTH;
        try {
            var st = level.getBlockState(feed);
            if (st.hasProperty(RadarFeedBlock.FACING)) {
                face = st.getValue(RadarFeedBlock.FACING);
            }
        } catch (Throwable ignored) {
        }
        for (int i = 1; i <= 12; i++) {
            RadarAntennaBlockEntity a = antennaAt(level, feed.relative(face.getOpposite(), i));
            if (a != null) {
                return a;
            }
            a = antennaAt(level, feed.relative(face, i));
            if (a != null) {
                return a;
            }
        }
        int r = 8;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    int d = dx * dx + dy * dy + dz * dz;
                    if (d == 0 || d > bestD) {
                        continue;
                    }
                    RadarAntennaBlockEntity a = antennaAt(level, feed.offset(dx, dy, dz));
                    if (a != null) {
                        best = a;
                        bestD = d;
                    }
                }
            }
        }
        return best;
    }

    @Nullable
    private static RadarAntennaBlockEntity antennaAt(Level level, BlockPos pos) {
        BlockEntity be = ExistingBlockEntities.get(level, pos);
        return be instanceof RadarAntennaBlockEntity ant ? ant : null;
    }
}
