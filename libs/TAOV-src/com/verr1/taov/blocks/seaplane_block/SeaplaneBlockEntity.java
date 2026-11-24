package com.verr1.taov.blocks.seaplane_block;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.vs.attachments.SeaplaneForceInducer;
import com.verr1.taov.foundation.vs.contexts.LogicalSeaplane;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class SeaplaneBlockEntity extends TaovBlockEntityBase {
   public static final Consumer<Double> EMPTY = d -> {
   };
   protected final SeaplaneProperty property = new SeaplaneProperty();

   public SeaplaneBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerDouble(this::rotDamp, this::setRotDamp, TaovNetKeys.ROT_DAMP);
      this.registerDouble(this::fwdDamp, this::setFwdDamp, TaovNetKeys.FWD_DAMP);
      this.registerDouble(this::buoyantFactor, this::setBuoyantFactor, TaovNetKeys.BUOYANCY_FACTOR);
   }

   public LogicalSeaplane getLogical() {
      return new LogicalSeaplane(this.property, false);
   }

   public LogicalSeaplane resetLogical() {
      return new LogicalSeaplane(this.property, true);
   }

   public void resetInducer() {
      this.syncInducer(SeaplaneForceInducer::getOrCreate, this::resetLogical);
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.syncInducer(SeaplaneForceInducer::getOrCreate, this::getLogical);
   }

   public void setRotDamp(double val) {
      this.property.rotDamp = -Math.max(0.0, val);
   }

   public double rotDamp() {
      return -this.property.rotDamp;
   }

   public double buoyantFactor() {
      return this.property.buoyantFactor;
   }

   public void setBuoyantFactor(double val) {
      this.property.buoyantFactor = val;
   }

   public double fwdDamp() {
      return -this.property.fwdDamp;
   }

   public void setFwdDamp(double val) {
      this.property.fwdDamp = -Math.abs(val);
   }
}
