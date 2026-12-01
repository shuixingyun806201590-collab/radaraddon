package com.yourname.radaraddon.quad;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class QuadFrameEntity extends BlockEntity {
    private final QuadPart[] parts = new QuadPart[4];
    private final Vec3[] targets = new Vec3[4];
    int nextSlot;
    private boolean powered;
    boolean firing;
    private boolean launcher;

    public QuadFrameEntity(BlockPos pos, BlockState state) { super(QuadRegistry.FRAME_ENTITY.get(), pos, state); }
    public QuadPart part(int slot) { return parts[slot]; }
    public Vec3 target(int slot) { return targets[slot]; }
    public boolean launcher() { return launcher; }

    public void setPart(int slot, QuadPart part) {
        BlockState before=getBlockState();
        storePart(slot,part);
        if(level!=null && before!=getBlockState()) level.setBlock(worldPosition,getBlockState(),Block.UPDATE_CLIENTS);
        sync();
    }

    // Moving frames have local BE positions, sometimes paired with a real Level. Never write that Level here.
    void storePart(int slot, QuadPart part) {
        parts[slot] = part;
        targets[slot] = null;
        if(part==QuadPart.ENGINE) launcher=true;
        if (part != null) {
            boolean tip = true;
            for (QuadPart loaded : parts) if (loaded != null && !loaded.isHead()) tip = false;
            if (tip != getBlockState().getValue(QuadFrameBlock.TIP))
                setBlockState(getBlockState().setValue(QuadFrameBlock.TIP, tip));
        }
    }

    public void setTarget(int slot, Vec3 target) {
        storeTarget(slot,target);
        sync();
    }
    void storeTarget(int slot,Vec3 target) { targets[slot]=parts[slot]==QuadPart.GPS && (target==null || Double.isFinite(target.lengthSqr()))?target:null; }

    public boolean powerRose(boolean now) {
        if (powered == now) return false;
        powered = now;
        setChanged();
        return now;
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        byte[] codes = new byte[4];
        for (int i = 0; i < codes.length; i++) {
            codes[i] = parts[i] == null ? 0 : parts[i].code();
            Vec3 target = targets[i];
            tag.remove("GPS"+i);
            if (target != null) {
                CompoundTag gps = new CompoundTag();
                gps.putDouble("X", target.x); gps.putDouble("Y", target.y); gps.putDouble("Z", target.z);
                tag.put("GPS" + i, gps);
            }
        }
        tag.putByteArray("Parts", codes);
        tag.putInt("Next", nextSlot);
        tag.putBoolean("Powered", powered);
        tag.putBoolean("Launcher",launcher);
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        byte[] codes = tag.getByteArray("Parts");
        launcher=tag.getBoolean("Launcher");
        for (int i = 0; i < 4; i++) {
            parts[i] = i < codes.length ? QuadPart.decode(codes[i]) : null;
            launcher|=parts[i]==QuadPart.ENGINE;
            targets[i] = null;
            if (parts[i] == QuadPart.GPS && tag.contains("GPS" + i, 10)) {
                CompoundTag gps = tag.getCompound("GPS" + i);
                Vec3 point = new Vec3(gps.getDouble("X"), gps.getDouble("Y"), gps.getDouble("Z"));
                if (Double.isFinite(point.lengthSqr())) targets[i] = point;
            }
        }
        nextSlot = Math.floorMod(tag.getInt("Next"), 4);
        powered = tag.getBoolean("Powered");
    }

    @Override public CompoundTag getUpdateTag() { return saveWithoutMetadata(); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
