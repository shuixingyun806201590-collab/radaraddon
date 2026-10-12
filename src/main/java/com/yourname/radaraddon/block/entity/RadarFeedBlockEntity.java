package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.radar.RadarFeedOps;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** 雷达馈源：频率 + 喇叭 HPBW。无 tick。 */
public class RadarFeedBlockEntity extends BlockEntity {

    private float ghz = RadarFeedOps.DEFAULT_GHZ;
    private float hpbw = RadarFeedOps.DEFAULT_HPBW;
    private int tuneCooldown;

    public RadarFeedBlockEntity(BlockPos pos, BlockState state) {
        this(RadarAddonMod.RADAR_FEED_ENTITY.get(), pos, state);
    }

    public RadarFeedBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public float ghz() {
        return RadarFeedOps.clampGhz(ghz);
    }

    public float hpbw() {
        return RadarFeedOps.clampHpbw(hpbw);
    }

    public int tuneCooldown() {
        return Math.max(0, tuneCooldown);
    }

    public void setTune(float ghz, float hpbw) {
        this.ghz = RadarFeedOps.clampGhz(ghz);
        this.hpbw = RadarFeedOps.clampHpbw(hpbw);
        this.tuneCooldown = RadarFeedOps.TUNE_COOLDOWN;
        setChanged();
    }

    public void tickCooldown() {
        if (tuneCooldown > 0) {
            tuneCooldown--;
            setChanged();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        RadarFeedOps.writeNbt(tag, ghz, hpbw);
        tag.putInt("FeedTuneCd", tuneCooldown);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        ghz = RadarFeedOps.ghzOf(tag);
        hpbw = RadarFeedOps.hpbwOf(tag);
        tuneCooldown = Math.max(0, tag.getInt("FeedTuneCd"));
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        RadarFeedOps.writeNbt(tag, ghz, hpbw);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
