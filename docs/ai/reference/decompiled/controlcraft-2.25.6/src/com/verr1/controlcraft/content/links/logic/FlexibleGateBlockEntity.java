package com.verr1.controlcraft.content.links.logic;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.digital.FlexibleGateLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.GateTypes;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.links.StringBooleans;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class FlexibleGateBlockEntity extends CimulinkBlockEntity<FlexibleGateLinkPort> {
   public static final NetworkKey AND = NetworkKey.create("is_and");
   public static final NetworkKey OUTPUT_MASK = NetworkKey.create("output_mask");
   public static final NetworkKey STATUS = NetworkKey.create("flexible_gate_status");
   public static final NetworkKey ADD_PORT = NetworkKey.create("add_flexible_port");
   public static final NetworkKey REMOVE_PORT = NetworkKey.create("remove_flexible_port");

   public FlexibleGateBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.buildRegistry(AND)
         .withBasic(SerializePort.of(this::getGateType, this::setGateType, SerializeUtils.ofEnum(GateTypes.class)))
         .withClient(ClientBuffer.ofEnum(GateTypes.class))
         .register();
      this.buildRegistry(OUTPUT_MASK)
         .withBasic(SerializePort.of(() -> this.linkPort().outputMask(), a -> this.linkPort().setOutputMask(a), SerializeUtils.BOOLEAN))
         .withClient(ClientBuffer.BOOLEAN.get())
         .register();
      this.buildRegistry(STATUS)
         .withBasic(SerializePort.of(() -> this.linkPort().getMask(), a -> this.linkPort().setMask(a), StringBooleans.SERIALIZER))
         .withClient(new ClientBuffer<>(StringBooleans.SERIALIZER, StringBooleans.class))
         .register();
      this.panel().registerUnit(ADD_PORT, this::addPort);
      this.panel().registerUnit(REMOVE_PORT, this::removePort);
   }

   public void setAnd(boolean isAnd) {
      this.linkPort().setAndGate(isAnd);
      MinecraftUtils.updateBlockState(this.m_58904_(), this.m_58899_(), (BlockState)this.m_58900_().m_61124_(FlexibleGateBlock.IS_AND, isAnd));
   }

   public boolean isAnd() {
      return this.linkPort().isAndGate();
   }

   public GateTypes getGateType() {
      return this.linkPort().isAndGate() ? GateTypes.AND : GateTypes.OR;
   }

   public void setGateType(GateTypes type) {
      if (type == GateTypes.AND) {
         this.setAnd(true);
      } else if (type == GateTypes.OR) {
         this.setAnd(false);
      }
   }

   public void addPort() {
      this.linkPort().setSize(this.linkPort().size() + 1);
   }

   public void removePort() {
      this.linkPort().setSize(this.linkPort().size() - 1);
   }

   protected FlexibleGateLinkPort create() {
      return new FlexibleGateLinkPort();
   }
}
