/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.utility.Couple
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.level.ItemLike
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.blocks.terminal;

import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.content.blocks.terminal.TerminalBlockEntity;
import com.verr1.controlcraft.foundation.data.terminal.TerminalRowData;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.registry.ControlCraftBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import org.jetbrains.annotations.NotNull;

public class WrappedChannel
implements ItemLike {
    private BlockPos pos;
    private int size = 0;
    private int validSize = 0;
    private final ArrayList<TerminalRowData> data = new ArrayList();
    private final CompoundTag inventoryTag = new CompoundTag();

    public WrappedChannel() {
    }

    public void overrideData(List<TerminalBlockEntity.TerminalChannel> channels, BlockPos pos, int validSize) {
        this.pos = pos;
        this.size = channels.size();
        this.validSize = validSize;
        this.data.clear();
        channels.stream().map(e -> new TerminalRowData(e.isListening(), e.getType(), e.latestValue(), e.getMinMax(), e.isBoolean(), e.isReversed())).forEach(this.data::add);
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.m_130064_(this.pos);
        buffer.writeInt(this.size);
        buffer.writeInt(this.validSize);
        for (int i = 0; i < this.size; ++i) {
            buffer.writeBoolean(this.data.get(i).enabled());
            buffer.m_130068_((Enum)this.data.get(i).type());
            buffer.writeDouble(this.data.get(i).value());
            buffer.writeDouble(((Double)this.data.get(i).min_max().get(true)).doubleValue());
            buffer.writeDouble(((Double)this.data.get(i).min_max().get(false)).doubleValue());
            buffer.writeBoolean(this.data.get(i).isBoolean());
            buffer.writeBoolean(this.data.get(i).isReversed());
        }
    }

    public CompoundTag inventoryTag() {
        return this.inventoryTag;
    }

    public WrappedChannel(FriendlyByteBuf buf) {
        this.pos = buf.m_130135_();
        this.size = buf.readInt();
        this.validSize = buf.readInt();
        for (int i = 0; i < this.size; ++i) {
            boolean enabled = buf.readBoolean();
            SlotType type = (SlotType)buf.m_130066_(SlotType.class);
            double value = buf.readDouble();
            double min = buf.readDouble();
            double max = buf.readDouble();
            boolean isBoolean = buf.readBoolean();
            boolean isReversed = buf.readBoolean();
            this.data.add(new TerminalRowData(enabled, type, value, (Couple<Double>)Couple.create((Object)min, (Object)max), isBoolean, isReversed));
        }
    }

    public void serialize(CompoundTag invNbt) {
        this.inventoryTag.m_128365_("items", (Tag)invNbt);
    }

    public CompoundTag saveToTag() {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("inv", (Tag)this.inventoryTag.m_128469_("items"));
        return tag;
    }

    public void loadFromTag(CompoundTag tag) {
        this.serialize(tag.m_128469_("inv"));
    }

    public BlockPos getPos() {
        return this.pos;
    }

    public int size() {
        return this.size;
    }

    public int validSize() {
        return this.validSize;
    }

    public ArrayList<TerminalRowData> data() {
        return this.data;
    }

    @NotNull
    public Item m_5456_() {
        return ControlCraftBlocks.TERMINAL_BLOCK.m_5456_();
    }
}

