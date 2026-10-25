/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler$Frequency
 *  com.simibubi.create.foundation.utility.Couple
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.ListTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.world.item.ItemStack
 */
package com.verr1.controlcraft.content.links.integration;

import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.terminal.TerminalBlockEntity;
import com.verr1.controlcraft.content.links.integration.IWirelessLinkProvider;
import com.verr1.controlcraft.foundation.redstone.$IRedstoneLinkable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

public class WirelessIO
implements $IRedstoneLinkable {
    public Couple<RedstoneLinkNetworkHandler.Frequency> key = TerminalBlockEntity.EMPTY_FREQUENCY;
    private final IWirelessLinkProvider delegate;
    public int lastReceivedStrength = 0;
    public double $lastReceivedStrength = 0.0;
    public boolean isInput;
    public String ioName = "";
    public boolean isRedundant = true;
    public boolean enabled;
    public Couple<Double> minMax = Couple.create((Object)0.0, (Object)1.0);

    public WirelessIO(IWirelessLinkProvider delegate) {
        this.delegate = delegate;
    }

    public int getTransmittedStrength() {
        if (!this.isInput && !this.isRedundant) {
            try {
                double out = this.delegate.linkCircuit().output(this.ioName);
                return (int)out;
            }
            catch (Exception e) {
                ControlCraft.LOGGER.error("Error while getting transmitted strength for circuit: {}", (Object)e.getMessage());
            }
        }
        return 0;
    }

    public void setAsInput(String name) {
        this.ioName = name;
        this.isInput = true;
        this.isRedundant = false;
    }

    public void setAsOutput(String name) {
        this.ioName = name;
        this.isInput = false;
        this.isRedundant = false;
    }

    public void setAsRedundant() {
        this.isRedundant = true;
        this.isInput = false;
        this.ioName = "Redundant";
    }

    private double select() {
        return this.delegate.useDecimalNetwork() ? this.$lastReceivedStrength : (double)this.lastReceivedStrength;
    }

    private void updateInput() {
        double ratio = this.select();
        double value = (Double)this.minMax.getFirst() + ratio * ((Double)this.minMax.getSecond() - (Double)this.minMax.getFirst());
        try {
            this.delegate.linkCircuit().input(this.ioName, value);
        }
        catch (Exception e) {
            ControlCraft.LOGGER.warn("io exception of circuit: {}", (Object)e.getMessage());
        }
    }

    @Override
    public double $getTransmittedStrength() {
        if (!this.isInput && !this.isRedundant && this.delegate.useDecimalNetwork()) {
            try {
                double out = this.delegate.linkCircuit().output(this.ioName);
                return out;
            }
            catch (Exception e) {
                ControlCraft.LOGGER.error("Error while getting transmitted decimal strength for circuit: {}", (Object)e.getMessage());
            }
        }
        return Double.NEGATIVE_INFINITY;
    }

    @Override
    public boolean isSource() {
        return !this.isInput;
    }

    public void setReceivedStrength(int power) {
        if (!this.isInput || this.delegate.useDecimalNetwork()) {
            return;
        }
        if (this.lastReceivedStrength == power) {
            return;
        }
        this.lastReceivedStrength = power;
        this.updateInput();
    }

    @Override
    public void $setReceivedStrength(double decimal) {
        if (!this.isInput || !this.delegate.useDecimalNetwork()) {
            return;
        }
        if (Math.abs(decimal - this.$lastReceivedStrength) < 1.0E-6) {
            return;
        }
        this.$lastReceivedStrength = decimal;
        this.updateInput();
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("key", (Tag)this.key.serializeEach(e -> e.getStack().serializeNBT()));
        tag.m_128359_("ioName", this.ioName);
        tag.m_128379_("isInput", this.isInput);
        tag.m_128379_("isRedundant", this.isRedundant);
        tag.m_128379_("enabled", this.enabled);
        tag.m_128347_("min", ((Double)this.minMax.getFirst()).doubleValue());
        tag.m_128347_("max", ((Double)this.minMax.getSecond()).doubleValue());
        return tag;
    }

    public void deserialize(CompoundTag tag) {
        this.key = Couple.deserializeEach((ListTag)tag.m_128437_("key", 10), e -> RedstoneLinkNetworkHandler.Frequency.of((ItemStack)ItemStack.m_41712_((CompoundTag)e)));
        this.ioName = tag.m_128461_("ioName");
        this.isInput = tag.m_128471_("isInput");
        this.isRedundant = tag.m_128471_("isRedundant");
        this.enabled = tag.m_128471_("enabled");
        this.minMax = Couple.create((Object)tag.m_128459_("min"), (Object)tag.m_128459_("max"));
    }

    public boolean isListening() {
        return this.enabled;
    }

    public boolean isAlive() {
        return !this.delegate.m_58901_();
    }

    public Couple<RedstoneLinkNetworkHandler.Frequency> getNetworkKey() {
        return this.key;
    }

    public BlockPos getLocation() {
        return this.delegate.m_58899_();
    }
}

