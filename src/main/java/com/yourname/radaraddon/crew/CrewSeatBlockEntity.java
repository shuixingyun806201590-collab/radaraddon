package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * CREW-P1: a crew seat's data (card 3.1). No ticker. {@code CrewSeatId} is made once when the seat is placed and travels with
 * the block entity NBT when VS moves the block into / out of a ship; that is how the seat entity finds its seat again (3.3).
 * {@code CrewResv} / {@code CrewResvUntil}: the boarding reservation. Who sits here is the seat entity's passenger, not stored
 * here. All keys are new and optional (an old or blank tag = new id, no reservation). Top-level.
 */
public class CrewSeatBlockEntity extends BlockEntity implements com.simibubi.create.content.contraptions.ITransformableBlockEntity {
    public static final String K_ID = "CrewSeatId", K_RESV = "CrewResv", K_RESV_UNTIL = "CrewResvUntil";

    private UUID seatId = UUID.randomUUID();
    @Nullable private UUID resv;
    private long resvUntil;
    private boolean indexed;
    private CompoundTag armament=new CompoundTag();
    public CompoundTag armament() { return armament.copy(); }
    public void setArmament(CompoundTag value) {
        if(armament.equals(value)) return;
        armament=value.copy();setChanged();
    }
    @Override public void transform(com.simibubi.create.content.contraptions.StructureTransform transform) {
        setArmament(CrewArmamentTransform.apply(armament,transform,CrewArmamentStore.frame(this).forward()));
    }

    public CrewSeatBlockEntity(BlockPos pos, BlockState state) {
        super(CrewContent.SEAT_BE, pos, state);
    }

    public UUID seatId() {
        return seatId;
    }

    @Nullable
    public UUID reservedBy() {
        return resv;
    }

    public long reservedUntil() {
        return resvUntil;
    }

    public void reserve(@Nullable UUID who, long until) {
        resv = who;
        resvUntil = who == null ? 0 : until;
        setChanged();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl) {
            CrewSeatIndex.add(seatId, sl.dimension(), worldPosition);
            indexed = true;
        }
    }

    @Override
    public void setRemoved() {
        unindex();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        unindex();
        super.onChunkUnloaded();
    }

    private void unindex() {
        if (indexed && level instanceof ServerLevel sl) CrewSeatIndex.remove(seatId, sl.dimension(), worldPosition);
        indexed = false;
    }

    @Override
    public void load(CompoundTag tag) {
        boolean wasIndexed = indexed;
        if (wasIndexed) unindex();
        super.load(tag);
        if (tag.hasUUID(K_ID)) seatId = tag.getUUID(K_ID);
        resv = tag.hasUUID(K_RESV) ? tag.getUUID(K_RESV) : null;
        resvUntil = tag.getLong(K_RESV_UNTIL);
        armament=tag.getCompound("CrewArmament").copy();
        if (wasIndexed && level instanceof ServerLevel sl) {
            CrewSeatIndex.add(seatId, sl.dimension(), worldPosition);
            indexed = true;
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putUUID(K_ID, seatId);
        if(!armament.isEmpty()) tag.put("CrewArmament",armament.copy());
        if (resv != null) {
            tag.putUUID(K_RESV, resv);
            tag.putLong(K_RESV_UNTIL, resvUntil);
        }
    }
}
