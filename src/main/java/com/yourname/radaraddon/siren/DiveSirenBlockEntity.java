package com.yourname.radaraddon.siren;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class DiveSirenBlockEntity extends BlockEntity {
    private final DiveSirenRotor rotor = new DiveSirenRotor();
    private DiveSirenConfig config = DiveSirenConfig.DEFAULT;
    private boolean inhibited, attached;
    private float angle, travel;

    public DiveSirenBlockEntity(BlockPos pos, BlockState state) {
        super(DiveSirenRegistry.BLOCK_ENTITY.get(), pos, state);
    }

    public DiveSirenConfig config() { return config; }
    public boolean inhibited() { return inhibited; }
    public boolean attached() { return attached; }
    public double speed() { return rotor.speed; }
    public double diveAngle() { return rotor.angle; }
    public float spool() { return rotor.spool; }
    public float rotorAngle(float partial) { return angle + travel * partial; }

    static void tick(Level level, BlockPos pos, BlockState state, DiveSirenBlockEntity device) {
        if (!VsPhysics.isLiveLevel(level)) return;
        var ship = VsPhysics.deviceCarrier(level, pos);
        if (level.isClientSide) {
            device.attached = device.rotor.stepClient(device.config, device.inhibited,
                    ship == null ? null : VsPhysics.linearVelocity(ship));
            device.angle = (device.angle + device.travel) % 360;
            device.travel = 126 * device.rotor.spool;
            return;
        }
        device.attached = ship != null;
        if (((level.getGameTime() + pos.asLong()) & 3) == 0) {
            boolean signal = level.hasNeighborSignal(pos);
            if (signal != device.inhibited) {
                device.inhibited = signal;
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
        }
        Vec3 velocity = VsPhysics.linearVelocity(ship);
        device.rotor.step(device.config, device.inhibited || ship == null, velocity.x, velocity.y, velocity.z);
        if (ship != null && device.rotor.spool > .01f && level instanceof ServerLevel server) {
            DiveSirenBroadcast.submit(server, ship, pos, velocity, device.rotor.spool, device.config.volumeScale());
        }
    }

    void configure(DiveSirenConfig value) {
        if (level == null || config.equals(value)) return;
        config = value;
        BlockState before = getBlockState();
        BlockState after = before.setValue(DiveSirenBlock.STYLE, config.style());
        setChanged();
        if (before != after) level.setBlock(worldPosition, after, Block.UPDATE_CLIENTS);
        else level.sendBlockUpdated(worldPosition, before, after, Block.UPDATE_CLIENTS);
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        config.save(tag);
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        config = DiveSirenConfig.read(tag);
        inhibited = tag.getBoolean("inhibited");
        float speed = tag.getFloat("rotation");
        rotor.spool = Float.isFinite(speed) ? Math.max(0, Math.min(1, speed)) : 0;
    }

    @Override public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        config.save(tag);
        // A late viewer starts in sync. Motion between configuration changes is predicted locally.
        tag.putBoolean("inhibited", inhibited);
        tag.putFloat("rotation", rotor.spool);
        return tag;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
