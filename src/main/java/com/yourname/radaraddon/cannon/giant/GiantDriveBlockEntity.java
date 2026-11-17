package com.yourname.radaraddon.cannon.giant;

import com.simibubi.create.content.contraptions.ITransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * ROT-2b power input: a Create stress consumer. The master reads {@link #getSpeed()} (rpm of the shaft behind; 0 when
 * overstressed or not connected). Stress impact per rpm like a mechanical press (heavy machine). Remembers its master as an
 * offset (so a moved gun stays whole). Top-level class.
 */
public class GiantDriveBlockEntity extends KineticBlockEntity implements ITransformableBlockEntity {
    /** Create stress impact (SU per rpm) of one power input. */
    public static final float STRESS = 16f;
    /** Offset to the master casing, or null when not formed. */
    @Nullable
    BlockPos master;

    @Nullable
    BlockPos masterPos() {
        return master == null ? null : worldPosition.offset(master);
    }

    public GiantDriveBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public float calculateStressApplied() {
        this.lastStressApplied = STRESS;
        return STRESS;
    }

    /** Turned about Y by a contraption: the master offset turns with it. */
    @Override
    public void transform(StructureTransform t) {
        if (!GiantMoved.turnsAboutY(t) || master == null) return;
        master = GiantMoved.turn(t, master);
        setChanged();
    }

    void redstoneDirty() {
        BlockPos m = masterPos();
        if (m != null && level != null && level.getBlockEntity(m) instanceof GiantCasingBlockEntity be) be.redstone = -1;
    }

    @Override
    protected void write(CompoundTag tag, boolean clientPacket) {
        super.write(tag, clientPacket);
        if (master != null && !clientPacket) tag.putLong("GiantMaster", master.asLong());
    }

    @Override
    protected void read(CompoundTag tag, boolean clientPacket) {
        super.read(tag, clientPacket);
        if (!clientPacket) master = tag.contains("GiantMaster") ? BlockPos.of(tag.getLong("GiantMaster")) : null;
    }
}
