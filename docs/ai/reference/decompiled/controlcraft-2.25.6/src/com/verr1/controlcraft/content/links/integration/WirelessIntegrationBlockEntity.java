package com.verr1.controlcraft.content.links.integration;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.terminal.TerminalBlockEntity;
import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.cimulink.game.misc.CircuitWirelessMenu;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.PlantProxy;
import com.verr1.controlcraft.foundation.cimulink.game.port.packaged.WrappedLinkPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.links.IntegrationPortStatus;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.registry.ControlCraftMenuTypes;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class WirelessIntegrationBlockEntity<W extends NamedComponent, T extends WrappedLinkPort<W>>
   extends CimulinkBlockEntity<T>
   implements MenuProvider,
   IWirelessLinkProvider {
   public static Serializer<List<IntegrationPortStatus>> CPS_SER = SerializeUtils.ofList(
      SerializeUtils.of(IntegrationPortStatus::serialize, IntegrationPortStatus::deserialize)
   );
   public static Serializer<Pair<List<IntegrationPortStatus>, List<IntegrationPortStatus>>> PAIR_SER = SerializeUtils.ofPair(CPS_SER);
   public static final NetworkKey CIRCUIT = NetworkKey.create("circuit");
   public static final NetworkKey DECIMAL = NetworkKey.create("decimal");
   public static final NetworkKey CHANNEL = NetworkKey.create("channel");
   public static final NetworkKey WRAPPER = NetworkKey.create("wrapper");
   private static final int MAX_CHANNEL_SIZE = 24;
   private final List<WirelessIO> io = new ArrayList<>(ArrayUtils.ListOf(24, () -> new WirelessIO(this)));
   private int validSize = 0;
   private final WrappedChannel wrapper;
   private boolean useDecimalNetwork = false;

   protected WirelessIntegrationBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.wrapper = new WrappedChannel(pos);
      this.buildRegistry(CIRCUIT)
         .withBasic(CompoundTagPort.of(() -> PAIR_SER.serialize(this.linkPort().viewStatus()), t -> this.setStatus(PAIR_SER.deserialize(t))))
         .withClient(ClientBuffer.UNIT.get())
         .runtimeOnly()
         .register();
      this.buildRegistry(DECIMAL)
         .withBasic(SerializePort.of(this::useDecimalNetwork, this::setUseDecimalNetwork, SerializeUtils.BOOLEAN))
         .withClient(ClientBuffer.BOOLEAN.get())
         .register();
      this.buildRegistry(WRAPPER).withBasic(CompoundTagPort.of(this.wrapper::saveToTag, this.wrapper::loadFromTag)).register();
      this.buildRegistry(CHANNEL).withBasic(CompoundTagPort.of(this::serializeIo, this::deserializeIo)).register();
   }

   public void openScreen(Player player) {
      this.wrapper.overrideData(this.io.subList(0, this.validSize));
      NetworkHooks.openScreen((ServerPlayer)player, this, this.wrapper::write);
   }

   @Override
   public boolean useDecimalNetwork() {
      return this.useDecimalNetwork;
   }

   public void setUseDecimalNetwork(boolean useDecimalNetwork) {
      this.useDecimalNetwork = useDecimalNetwork;
   }

   @Override
   public W linkCircuit() {
      return this.linkPort().component();
   }

   public PlantProxy linkProxy() {
      return this.linkPort().proxy();
   }

   protected void setStatus(Pair<List<IntegrationPortStatus>, List<IntegrationPortStatus>> statues) {
      this.linkPort().setStatus(statues);
      this.updateIOName();
   }

   protected void updateIOName() {
      AtomicInteger ioIndex = new AtomicInteger(0);
      this.linkProxy().inputsExcludeSignals().forEach(s -> {
         int ioId = ioIndex.get();
         if (ioId < this.io.size()) {
            ioIndex.getAndIncrement();
            WirelessIO wirelessIOx = this.io.get(ioId);
            wirelessIOx.setAsInput(s);
         }
      });
      this.linkProxy().outputs().forEach(s -> {
         int ioId = ioIndex.get();
         if (ioId < this.io.size()) {
            ioIndex.getAndIncrement();
            WirelessIO wirelessIOx = this.io.get(ioId);
            wirelessIOx.setAsOutput(s);
         }
      });

      for (int i = ioIndex.get(); i < this.io.size(); i++) {
         WirelessIO wirelessIO = this.io.get(i);
         wirelessIO.setAsRedundant();
      }

      this.validSize = ioIndex.get();
   }

   protected void removeFromNetwork() {
      this.io.forEach(e -> {
         ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.removeFromNetwork(this.f_58857_, e);
         Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(this.f_58857_, e);
      });
   }

   protected void addToNetwork() {
      this.io.stream().filter(o -> !o.isRedundant).forEach(e -> {
         ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.addToNetwork(this.f_58857_, e);
         Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(this.f_58857_, e);
      });
   }

   protected CompoundTag serializeIo() {
      CompoundTag tag = new CompoundTag();

      for (int i = 0; i < 24; i++) {
         WirelessIO wirelessIO = this.io.get(i);
         tag.m_128365_("io" + i, wirelessIO.serialize());
      }

      return tag;
   }

   protected void deserializeIo(CompoundTag tag) {
      for (int i = 0; i < 24; i++) {
         WirelessIO wirelessIO = this.io.get(i);
         wirelessIO.deserialize(tag.m_128469_("io" + i));
      }
   }

   @Override
   protected void initializeExtra() {
      super.initializeExtra();
      this.addToNetwork();
      this.updateIOName();
   }

   public void setWithIoSettings(List<IoSettings> settings) {
      this.removeFromNetwork();
      int size = Math.min(settings.size(), this.io.size());

      for (int i = 0; i < size; i++) {
         IoSettings setting = settings.get(i);
         WirelessIO wirelessIO = this.io.get(i);
         wirelessIO.enabled = setting.enabled();
         wirelessIO.minMax = Couple.create(setting.min(), setting.max());
      }

      this.addToNetwork();
   }

   @Override
   public void remove() {
      super.remove();
      this.removeFromNetwork();
   }

   public void updateKeys(List<Couple<Frequency>> newKeys) {
      this.removeFromNetwork();

      for (int i = 0; i < Math.min(newKeys.size(), this.io.size()); i++) {
         this.io.get(i).key = newKeys.get(i);
      }

      this.addToNetwork();
   }

   public void setFrequency() {
      List<Couple<Frequency>> newKeys = new ArrayList<>();

      for (int i = 0; i < this.wrapper.ioDatas.size(); i++) {
         newKeys.add(toFrequency(this.wrapper, i));
      }

      this.updateKeys(newKeys);
      this.m_6596_();
   }

   @Override
   public void tickServer() {
      super.tickServer();
      this.updateTransmission();
   }

   public void updateTransmission() {
      this.io.stream().filter(io -> io.enabled && !io.isInput).forEach(wirelessIO -> {
         if (this.useDecimalNetwork) {
            ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.updateNetworkOf(this.f_58857_, wirelessIO);
         } else {
            Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(this.f_58857_, wirelessIO);
         }
      });
   }

   @NotNull
   public Component m_5446_() {
      return Component.m_237113_("circuit");
   }

   @Nullable
   public AbstractContainerMenu m_7208_(int id, @NotNull Inventory inv, @NotNull Player player) {
      return new CircuitWirelessMenu((MenuType<?>)ControlCraftMenuTypes.CIRCUIT.get(), id, inv, this.wrapper);
   }

   public static ItemStackHandler getFrequencyItems(WrappedChannel contentHolder) {
      ItemStackHandler newInv = new ItemStackHandler(48);
      CompoundTag invNBT = contentHolder.inventoryTag().m_128469_("items");
      if (!invNBT.m_128456_()) {
         newInv.deserializeNBT(invNBT);
      }

      return newInv.getSlots() != 48 ? new ItemStackHandler(48) : newInv;
   }

   public static Couple<Frequency> toFrequency(WrappedChannel controller, int slot) {
      ItemStackHandler frequencyItems = getFrequencyItems(controller);

      try {
         return Couple.create(Frequency.of(frequencyItems.getStackInSlot(2 * slot)), Frequency.of(frequencyItems.getStackInSlot(2 * slot + 1)));
      } catch (IndexOutOfBoundsException var4) {
         return TerminalBlockEntity.EMPTY_FREQUENCY;
      }
   }
}
