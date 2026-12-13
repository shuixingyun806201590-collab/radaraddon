package com.yourname.radaraddon.linecharge;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Root (BACK) cell of the UR-77 launcher: only the fire time (for the raise / empty-bay model) and the redstone edge.
 * The rope itself is LineChargeSavedData's, independent of this block being loaded or still there.
 */
public class LineChargeLauncherBlockEntity extends BlockEntity {
    /** The first native tick at which another charge may enter the bay. */
    public static final int RELOAD_TICKS=LineChargeGeometry.RELEASE_TICKS+9;
    /** Game time of the last fire command; -1 = stowed. */
    private long fireTick=-1;
    private boolean powered;
    /** Diagnostic throttle only; no static world retention or persisted gameplay state. */
    private long feedbackWarningTick=Long.MIN_VALUE;
    public LineChargeLauncherBlockEntity(BlockPos pos,BlockState state){super(LineChargeRegistry.LAUNCHER_BE.get(),pos,state);}
    public long fireTick(){return fireTick;}
    boolean powered(){return powered;}
    void powered(boolean on){if(powered!=on){powered=on;setChanged();}}
    /** Reload is refused while the rocket is still leaving the bay. */
    public boolean mayReload(long now){return fireTick<0||now>=fireTick&&now-fireTick>=RELOAD_TICKS;}
    void fired(long now){fireTick=now;changed();}
    void reloaded(){fireTick=-1;changed();}
    void feedbackFailed(net.minecraft.server.level.ServerLevel world,BlockPos address,RuntimeException failure){
        long now=world.getGameTime();
        if(feedbackWarningTick==Long.MIN_VALUE||now<feedbackWarningTick||now-feedbackWarningTick>=200){
            feedbackWarningTick=now;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[line-charge] Accepted launch feedback failed at {}",address,failure);
        }
    }
    private void changed(){
        setChanged();
        if(com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.changed(this))return;
        if(level!=null&&!level.isClientSide)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);
    }
    @Override protected void saveAdditional(CompoundTag n){super.saveAdditional(n);n.putLong("Ur77Fire",fireTick);n.putBoolean("Ur77Powered",powered);}
    @Override public void load(CompoundTag n){super.load(n);fireTick=n.contains("Ur77Fire")?n.getLong("Ur77Fire"):-1;powered=n.getBoolean("Ur77Powered");}
    @Override public CompoundTag getUpdateTag(){CompoundTag n=new CompoundTag();n.putLong("Ur77Fire",fireTick);return n;}
    @Override public void handleUpdateTag(CompoundTag n){fireTick=n.contains("Ur77Fire")?n.getLong("Ur77Fire"):-1;}
    @Override public Packet<ClientGamePacketListener> getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public void onDataPacket(net.minecraft.network.Connection net,ClientboundBlockEntityDataPacket pkt){if(pkt.getTag()!=null)handleUpdateTag(pkt.getTag());}
    /** Both cells plus the raised cover. */
    @Override public AABB getRenderBoundingBox(){return new AABB(worldPosition).inflate(2,2.5,2);}
}
