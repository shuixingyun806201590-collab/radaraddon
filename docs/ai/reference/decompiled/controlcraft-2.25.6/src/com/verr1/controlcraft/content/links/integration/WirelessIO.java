package com.verr1.controlcraft.content.links.integration;

import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.terminal.TerminalBlockEntity;
import com.verr1.controlcraft.foundation.redstone.$IRedstoneLinkable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

public class WirelessIO implements $IRedstoneLinkable {
   public Couple<Frequency> key = TerminalBlockEntity.EMPTY_FREQUENCY;
   private final IWirelessLinkProvider delegate;
   public int lastReceivedStrength = 0;
   public double $lastReceivedStrength = 0.0;
   public boolean isInput;
   public String ioName = "";
   public boolean isRedundant = true;
   public boolean enabled;
   public Couple<Double> minMax = Couple.create(0.0, 1.0);

   public WirelessIO(IWirelessLinkProvider delegate) {
      this.delegate = delegate;
   }

   public int getTransmittedStrength() {
      if (!this.isInput && !this.isRedundant) {
         try {
            double out = this.delegate.linkCircuit().output(this.ioName);
            return (int)out;
         } catch (Exception var3) {
            ControlCraft.LOGGER.error("Error while getting transmitted strength for circuit: {}", var3.getMessage());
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
      } catch (Exception var6) {
         ControlCraft.LOGGER.warn("io exception of circuit: {}", var6.getMessage());
      }
   }

   @Override
   public double $getTransmittedStrength() {
      if (!this.isInput && !this.isRedundant && this.delegate.useDecimalNetwork()) {
         try {
            return this.delegate.linkCircuit().output(this.ioName);
         } catch (Exception var3) {
            ControlCraft.LOGGER.error("Error while getting transmitted decimal strength for circuit: {}", var3.getMessage());
         }
      }

      return Double.NEGATIVE_INFINITY;
   }

   @Override
   public boolean isSource() {
      return !this.isInput;
   }

   public void setReceivedStrength(int power) {
      if (this.isInput && !this.delegate.useDecimalNetwork()) {
         if (this.lastReceivedStrength != power) {
            this.lastReceivedStrength = power;
            this.updateInput();
         }
      }
   }

   @Override
   public void $setReceivedStrength(double decimal) {
      if (this.isInput && this.delegate.useDecimalNetwork()) {
         if (!(Math.abs(decimal - this.$lastReceivedStrength) < 1.0E-6)) {
            this.$lastReceivedStrength = decimal;
            this.updateInput();
         }
      }
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128365_("key", this.key.serializeEach(e -> e.getStack().serializeNBT()));
      tag.m_128359_("ioName", this.ioName);
      tag.m_128379_("isInput", this.isInput);
      tag.m_128379_("isRedundant", this.isRedundant);
      tag.m_128379_("enabled", this.enabled);
      tag.m_128347_("min", (Double)this.minMax.getFirst());
      tag.m_128347_("max", (Double)this.minMax.getSecond());
      return tag;
   }

   public void deserialize(CompoundTag tag) {
      this.key = Couple.deserializeEach(tag.m_128437_("key", 10), e -> Frequency.of(ItemStack.m_41712_(e)));
      this.ioName = tag.m_128461_("ioName");
      this.isInput = tag.m_128471_("isInput");
      this.isRedundant = tag.m_128471_("isRedundant");
      this.enabled = tag.m_128471_("enabled");
      this.minMax = Couple.create(tag.m_128459_("min"), tag.m_128459_("max"));
   }

   public boolean isListening() {
      return this.enabled;
   }

   public boolean isAlive() {
      return !this.delegate.m_58901_();
   }

   public Couple<Frequency> getNetworkKey() {
      return this.key;
   }

   public BlockPos getLocation() {
      return this.delegate.m_58899_();
   }
}
