/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.Create
 *  com.simibubi.create.content.redstone.link.IRedstoneLinkable
 *  com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler$Frequency
 *  com.simibubi.create.foundation.utility.Couple
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.ListTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.MenuProvider
 *  net.minecraft.world.entity.player.Inventory
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.inventory.AbstractContainerMenu
 *  net.minecraft.world.inventory.MenuType
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.level.LevelAccessor
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.items.ItemStackHandler
 *  net.minecraftforge.network.NetworkHooks
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.blocks.terminal;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.blocks.terminal.WrappedChannel;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.redstone.$IRedstoneLinkable;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.redstone.RemoteReceiver;
import com.verr1.controlcraft.foundation.redstone.TerminalMenu;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.registry.ControlCraftMenuTypes;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class TerminalBlockEntity
extends OnShipBlockEntity
implements MenuProvider {
    public static final Couple<RedstoneLinkNetworkHandler.Frequency> EMPTY_FREQUENCY = Couple.create((Object)RedstoneLinkNetworkHandler.Frequency.EMPTY, (Object)RedstoneLinkNetworkHandler.Frequency.EMPTY);
    public static final int MAX_CHANNEL_SIZE = 16;
    public static final NetworkKey RECEIVER = NetworkKey.create("receiver");
    public static final NetworkKey CHANNEL = NetworkKey.create("channel");
    public static final NetworkKey WRAPPER = NetworkKey.create("wrapper");
    private final RemoteReceiver remoteReceiver = new RemoteReceiver();
    private final ArrayList<TerminalChannel> channels = new ArrayList();
    private final WrappedChannel wrapper = new WrappedChannel();

    public TerminalBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        for (int i = 0; i < 16; ++i) {
            this.channels.add(new TerminalChannel(i));
        }
        this.buildRegistry(CHANNEL).withBasic(CompoundTagPort.of(this::serializeChannels, this::deserializeChannels)).register();
        this.buildRegistry(WRAPPER).withBasic(CompoundTagPort.of(this.wrapper::saveToTag, this.wrapper::loadFromTag)).register();
        this.buildRegistry(RECEIVER).withBasic(CompoundTagPort.of(this.remoteReceiver::serialize, this.remoteReceiver::deserialize)).register();
    }

    public void syncWithAttached() {
        BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, this.m_58899_().m_121945_(this.getDirection().m_122424_()), IReceiver.class).map(IReceiver::receiver).ifPresentOrElse(this.remoteReceiver::adjustTo, this.remoteReceiver::reset);
    }

    private void removeFromNetwork() {
        this.channels.forEach(e -> Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork((LevelAccessor)this.f_58857_, (IRedstoneLinkable)e));
    }

    private void addToNetwork() {
        this.channels.forEach(e -> Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork((LevelAccessor)this.f_58857_, (IRedstoneLinkable)e));
    }

    public void updateKeys(List<Couple<RedstoneLinkNetworkHandler.Frequency>> newKeys) {
        this.removeFromNetwork();
        for (int i = 0; i < Math.min(newKeys.size(), this.channels.size()); ++i) {
            this.channels.get((int)i).key = newKeys.get(i);
        }
        this.addToNetwork();
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.syncWithAttached();
    }

    public void openScreen(Player player) {
        this.wrapper.overrideData(this.channels, this.m_58899_(), this.remoteReceiver.validSize());
        NetworkHooks.openScreen((ServerPlayer)((ServerPlayer)player), (MenuProvider)this, this.wrapper::write);
    }

    public String getAttachedDeviceName() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return "Should Not Called On Client";
        }
        return BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, this.m_58899_().m_121945_(this.getDirection().m_122424_()), IReceiver.class).map(IReceiver::receiverName).orElse("Not Attached");
    }

    public void deviceChanged() {
        BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, this.m_58899_().m_121945_(this.getDirection().m_122424_()), BlockEntity.class).ifPresent(BlockEntity::m_6596_);
    }

    public void setMinMax(List<Couple<Double>> min_max) {
        for (int i = 0; i < Math.min(min_max.size(), this.channels.size()); ++i) {
            this.channels.get(i).setMinMax(min_max.get(i));
        }
        this.m_6596_();
        this.deviceChanged();
    }

    public void setReversed(List<Boolean> row_reversed) {
        for (int i = 0; i < Math.min(row_reversed.size(), this.channels.size()); ++i) {
            this.channels.get(i).setReversed(row_reversed.get(i));
        }
        this.m_6596_();
        this.deviceChanged();
    }

    public void setEnabled(List<Boolean> enabled) {
        for (int i = 0; i < Math.min(enabled.size(), this.channels.size()); ++i) {
            this.channels.get(i).setEnabled(enabled.get(i));
        }
        this.m_6596_();
    }

    public void setFrequency() {
        ArrayList<Couple<RedstoneLinkNetworkHandler.Frequency>> newKeys = new ArrayList<Couple<RedstoneLinkNetworkHandler.Frequency>>();
        for (int i = 0; i < this.channels.size(); ++i) {
            newKeys.add(TerminalBlockEntity.toFrequency(this.wrapper, i));
        }
        this.updateKeys(newKeys);
        this.m_6596_();
    }

    @Override
    public void initialize() {
        super.initialize();
        this.syncWithAttached();
        this.addToNetwork();
    }

    private CompoundTag serializeChannels() {
        CompoundTag wrap = new CompoundTag();
        CompoundTag channelTag = new CompoundTag();
        this.channels.forEach(e -> channelTag.m_128365_("channel_" + this.channels.indexOf(e), (Tag)e.serialize()));
        wrap.m_128365_("channel tags", (Tag)channelTag);
        return wrap;
    }

    private void deserializeChannels(CompoundTag wrap) {
        CompoundTag channelTag = wrap.m_128469_("channel tags");
        this.channels.forEach(e -> e.deserialize(channelTag.m_128469_("channel_" + this.channels.indexOf(e))));
    }

    public static ItemStackHandler getFrequencyItems(WrappedChannel contentHolder) {
        ItemStackHandler newInv = new ItemStackHandler(32);
        CompoundTag invNBT = contentHolder.inventoryTag().m_128469_("items");
        if (!invNBT.m_128456_()) {
            newInv.deserializeNBT(invNBT);
        }
        if (newInv.getSlots() != 32) {
            return new ItemStackHandler(32);
        }
        return newInv;
    }

    public static Couple<RedstoneLinkNetworkHandler.Frequency> toFrequency(WrappedChannel controller, int slot) {
        ItemStackHandler frequencyItems = TerminalBlockEntity.getFrequencyItems(controller);
        try {
            return Couple.create((Object)RedstoneLinkNetworkHandler.Frequency.of((ItemStack)frequencyItems.getStackInSlot(2 * slot)), (Object)RedstoneLinkNetworkHandler.Frequency.of((ItemStack)frequencyItems.getStackInSlot(2 * slot + 1)));
        }
        catch (IndexOutOfBoundsException e) {
            return EMPTY_FREQUENCY;
        }
    }

    @NotNull
    public Component m_5446_() {
        return Component.m_237113_((String)"_");
    }

    @Nullable
    public AbstractContainerMenu m_7208_(int id, @NotNull Inventory inv, @NotNull Player player) {
        return new TerminalMenu((MenuType)ControlCraftMenuTypes.TERMINAL.get(), id, inv, this.wrapper);
    }

    public class TerminalChannel
    implements $IRedstoneLinkable {
        private Couple<RedstoneLinkNetworkHandler.Frequency> key = EMPTY_FREQUENCY;
        private boolean isReversed;
        private boolean enabled;
        private boolean isBoolean;
        private int lastAppliedSignal = 0;
        private double $lastAppliedSignal = 0.0;
        private final int index;

        public TerminalChannel(int control) {
            this.index = control;
        }

        public int getTransmittedStrength() {
            return 0;
        }

        public void setBoolean(boolean aBoolean) {
            this.isBoolean = aBoolean;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
            TerminalBlockEntity.this.remoteReceiver.get((int)this.index).enabled = enabled;
        }

        public void setReversed(boolean reversed) {
            this.isReversed = reversed;
        }

        public void setMinMax(Couple<Double> minMax) {
            TerminalBlockEntity.this.remoteReceiver.get((int)this.index).min_max = minMax;
        }

        public boolean isListening() {
            return this.enabled;
        }

        public boolean isAlive() {
            return !TerminalBlockEntity.this.m_58901_();
        }

        public void setReceivedStrength(int signal) {
            if (signal == this.lastAppliedSignal) {
                return;
            }
            if (this.isReversed && this.isBoolean) {
                signal = 15 - signal;
            }
            this.lastAppliedSignal = signal;
            TerminalBlockEntity.this.remoteReceiver.accept(this.combine(), this.index);
        }

        public double combine() {
            return (double)this.lastAppliedSignal + this.$lastAppliedSignal;
        }

        @Override
        public void $setReceivedStrength(double decimal) {
            if (Math.abs(decimal - this.$lastAppliedSignal) < 1.0E-6) {
                return;
            }
            if (this.isReversed && this.isBoolean) {
                decimal = 1.0 - decimal;
            }
            this.$lastAppliedSignal = decimal;
            TerminalBlockEntity.this.remoteReceiver.accept(this.combine(), this.index);
        }

        @Override
        public double $getTransmittedStrength() {
            return 0.0;
        }

        @Override
        public boolean isSource() {
            return false;
        }

        public Couple<RedstoneLinkNetworkHandler.Frequency> getNetworkKey() {
            return this.key;
        }

        public BlockPos getLocation() {
            return TerminalBlockEntity.this.m_58899_();
        }

        public CompoundTag serialize() {
            return CompoundTagBuilder.create().withListTag("key", this.key.serializeEach(e -> e.getStack().serializeNBT())).withCompound("isReversed", SerializeUtils.BOOLEAN.serialize(this.isReversed)).withCompound("enabled", SerializeUtils.BOOLEAN.serialize(this.enabled)).withCompound("isBoolean", SerializeUtils.BOOLEAN.serialize(this.isBoolean)).build();
        }

        public void deserialize(CompoundTag tag) {
            try {
                this.key = Couple.deserializeEach((ListTag)tag.m_128437_("key", 10), e -> RedstoneLinkNetworkHandler.Frequency.of((ItemStack)ItemStack.m_41712_((CompoundTag)e)));
                this.isReversed = SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isReversed"));
                this.enabled = SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("enabled"));
                this.isBoolean = SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isBoolean"));
            }
            catch (Exception e2) {
                ControlCraft.LOGGER.error("Some Slot didn't get properly deserialized {}", (Object)e2.toString());
            }
        }

        public boolean isBoolean() {
            return this.isBoolean;
        }

        public boolean isReversed() {
            return this.isReversed;
        }

        public Couple<Double> getMinMax() {
            return TerminalBlockEntity.this.remoteReceiver.get((int)this.index).min_max;
        }

        public SlotType getType() {
            return TerminalBlockEntity.this.remoteReceiver.get((int)this.index).type;
        }

        public double latestValue() {
            return TerminalBlockEntity.this.remoteReceiver.get(this.index).latestValue();
        }
    }
}

