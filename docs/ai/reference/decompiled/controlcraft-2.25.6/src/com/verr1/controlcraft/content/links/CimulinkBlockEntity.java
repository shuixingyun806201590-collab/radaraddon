package com.verr1.controlcraft.content.links;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.compact.vmod.version.CimulinkSerializations;
import com.verr1.controlcraft.content.compact.vmod.version.VSchematicCompactCimulinkV1;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.ILinkableBlock;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.links.ConnectionStatus;
import com.verr1.controlcraft.foundation.data.links.ValueStatus;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class CimulinkBlockEntity<T extends BlockLinkPort> extends OnShipBlockEntity implements ILinkableBlock, IHaveGoggleInformation {
   private final T linkPort;
   private boolean isInitialized = false;
   private IRenderer renderer;

   protected void initializeEarly() {
   }

   protected void initializeExtra() {
   }

   @Override
   protected void readExtra(CompoundTag compound) {
      CimulinkSerializations.INSTANCE.finalize(this, compound);
   }

   public void m_142339_(@NotNull Level level) {
      super.m_142339_(level);
      this.linkPort.setWorldBlockPos(WorldBlockPos.of(level, this.m_58899_()));
   }

   @Override
   public final void initializeServer() {
      super.initializeServer();
      this.initializeEarly();
      this.linkStorage().ifPresent(s -> s.set(this.getWorldBlockPos(), this.deviceName()));
      this.initializeExtra();
      this.isInitialized = true;
      this.syncForNear(false, new NetworkKey[]{SharedKeys.CONNECTION_STATUS, SharedKeys.VALUE_STATUS});
      ControlCraft.LOGGER.debug("be at {} finish initialization", this.m_58899_().m_123344_());
      this.linkPort.setInitialized();
   }

   public boolean initialized() {
      return this.isInitialized;
   }

   public IRenderer renderer() {
      return this.renderer;
   }

   protected abstract T create();

   public CimulinkBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.linkPort = this.create();
      this.buildRegistry(SharedKeys.BLP).withBasic(CompoundTagPort.of(() -> this.linkPort().serialize(), tag -> this.linkPort().deserialize(tag))).register();
      this.registerPartial(
         SharedKeys.CONNECTION_STATUS, () -> ConnectionStatus.summarize(this.linkPort()), ConnectionStatus::deserialize, ConnectionStatus.class
      );
      this.registerPartial(SharedKeys.VALUE_STATUS, () -> ValueStatus.summarize(this.linkPort()), ValueStatus::deserialize, ValueStatus.class);
      DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> this.renderer = new CimulinkRenderer(this));
   }

   public List<VSchematicCompactCimulinkV1.CenterAndId> collectVModCompact() {
      return this.linkPort().collectVModCompact();
   }

   private <R> void registerPartial(NetworkKey key, Supplier<CompoundTag> ser, Function<CompoundTag, R> d_ser, Class<R> clazz) {
      this.buildRegistry(key).withBasic(CompoundTagPort.of(ser, $ -> {
      })).withClient(new ClientBuffer<>(SerializeUtils.of($ -> new CompoundTag(), d_ser), clazz)).dispatchToSync().runtimeOnly().register();
   }

   @OnlyIn(Dist.CLIENT)
   private void requestConnectionStatusOnFocus() {
      if (this.beingLookedAt()) {
         this.handler().request(SharedKeys.CONNECTION_STATUS);
      }
   }

   @OnlyIn(Dist.CLIENT)
   boolean beingLookedAt() {
      BlockPos p = MinecraftUtils.lookingAtPos();
      return p != null && p.equals(this.m_58899_());
   }

   @OnlyIn(Dist.CLIENT)
   private void requestValueStatusOnFocus() {
      if (this.beingLookedAt()) {
         this.handler().request(SharedKeys.VALUE_STATUS);
      }
   }

   @Override
   public void tickClient() {
      super.tickClient();
      this.requestValueStatusOnFocus();
      this.renderer().tick();
   }

   @Override
   public void removeServer() {
      super.removeServer();
      this.linkPort().quit();
      this.linkStorage().ifPresent(s -> s.remove(this.getWorldBlockPos()));
   }

   @Override
   public void lazyTickClient() {
      super.lazyTickClient();
      this.requestConnectionStatusOnFocus();
   }

   @Override
   public void setDeviceName(String name) {
      this.linkPort().setName(name);
   }

   @Override
   public String deviceName() {
      return this.linkPort().name();
   }

   @Override
   public void tickServer() {
      super.tickServer();
      if (BlockPropertyConfig._ALWAYS_REQUEST_PORT_INFO) {
         this.sendPortValueUpdate();
      }
   }

   public void sendPortValueUpdate() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         this.syncForNear(false, new NetworkKey[]{SharedKeys.VALUE_STATUS});
      }
   }

   public void sendPortConnectUpdate() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         this.syncForNear(false, new NetworkKey[]{SharedKeys.CONNECTION_STATUS});
      }
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      if (this.linkPort() != null) {
         this.linkPort().removeInvalid();
         this.linkStorage().ifPresent(s -> s.set(this.getWorldBlockPos(), this.deviceName()));
         this.syncForNear(false, new NetworkKey[]{SharedKeys.COMPONENT_NAME});
      }
   }

   @Nullable
   public ConnectionStatus readClientConnectionStatus() {
      return this.handler().readClientBuffer(SharedKeys.CONNECTION_STATUS, ConnectionStatus.class);
   }

   public boolean isValueStatusDirty() {
      return this.handler().isAnyDirty(SharedKeys.VALUE_STATUS);
   }

   public boolean isConnectionStatusDirty() {
      return this.handler().isAnyDirty(SharedKeys.VALUE_STATUS);
   }

   public void setValueStatueDirty() {
      this.handler().setDirty(SharedKeys.VALUE_STATUS);
   }

   public void setConnectionStatusDirty() {
      this.handler().setDirty(SharedKeys.CONNECTION_STATUS);
   }

   @Nullable
   public ValueStatus readClientValueStatus() {
      return this.handler().readClientBuffer(SharedKeys.VALUE_STATUS, ValueStatus.class);
   }

   public String readClientComponentName() {
      return this.handler().readClientBuffer(SharedKeys.COMPONENT_NAME, String.class);
   }

   public Direction getVertical() {
      Direction dir = this.getDirection();
      return MinecraftUtils.getVerticalDirectionSimple(dir);
   }

   public Direction getHorizontal() {
      return this.getVertical().m_175362_(this.getDirection().m_122434_());
   }

   @Override
   public T linkPort() {
      return Objects.requireNonNull(this.linkPort);
   }

   public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
      if (this.f_58857_ == null) {
         return false;
      } else {
         if (isPlayerSneaking) {
            tooltip.addAll(makeDetailedToolTip(this.readClientConnectionStatus(), this.f_58857_));
         } else {
            tooltip.addAll(makeToolTip(this.readClientValueStatus(), this.readClientConnectionStatus()));
         }

         return true;
      }
   }

   public static List<Component> makeToolTip(ValueStatus vs, ConnectionStatus cs) {
      if (vs != null && cs != null) {
         int inSize = Math.min(vs.inputValues.size(), cs.inputs.size());
         int outSize = Math.min(vs.outputValues.size(), cs.outputs.size());
         Component inTitle = Component.m_237113_("Inputs").m_130938_(s -> s.m_131140_(ChatFormatting.DARK_BLUE));
         Component outTitle = Component.m_237113_("Outputs").m_130938_(s -> s.m_131140_(ChatFormatting.DARK_RED));
         List<Component> inputComponents = new ArrayList<>();
         IntStream.range(0, inSize)
            .forEach(i -> inputComponents.add(Component.m_237113_(cs.inputs.get(i) + ": [" + "%.2f".formatted(vs.inputValues.get(i)) + "]")));
         List<Component> outputComponents = new ArrayList<>();
         IntStream.range(0, outSize)
            .forEach(i -> outputComponents.add(Component.m_237113_(cs.outputs.get(i) + ": [" + "%.2f".formatted(vs.outputValues.get(i)) + "]")));
         ArrayList<Component> result = new ArrayList<>();
         result.add(Component.m_237113_("    Values:").m_130940_(ChatFormatting.GOLD));
         result.add(inTitle);
         result.addAll(inputComponents);
         result.add(outTitle);
         result.addAll(outputComponents);
         return result;
      } else {
         return List.of();
      }
   }

   public static List<Component> makeDetailedToolTip(ConnectionStatus cs, Level world) {
      if (cs == null) {
         return List.of();
      } else {
         MutableComponent in = Component.m_237113_("in:").m_130938_(s -> s.m_131140_(ChatFormatting.BLUE).m_131136_(true));
         List<Component> inputComponents = new ArrayList<>();
         cs.inputPorts
            .forEach(
               (inName, outBp) -> inputComponents.add(
                     Component.m_237113_("  " + inName + " <-")
                        .m_130938_(s -> s.m_131140_(ChatFormatting.BLUE))
                        .m_7220_(
                           Component.m_237113_("[" + ConnectionStatus.mapToName(outBp.pos().pos(), world) + ":" + outBp.portName() + "]")
                              .m_130938_(s -> s.m_131140_(ChatFormatting.DARK_AQUA).m_131162_(true))
                        )
                  )
            );
         MutableComponent out = Component.m_237113_("out: ").m_130938_(s -> s.m_131140_(ChatFormatting.RED).m_131136_(true));
         List<Component> outputComponents = new ArrayList<>();
         cs.outputPorts
            .forEach(
               (outName, inBps) -> {
                  outputComponents.add(Component.m_237113_("  " + outName + "->").m_130938_(s -> s.m_131140_(ChatFormatting.RED)));
                  inBps.forEach(
                     inBp -> outputComponents.add(
                           Component.m_237113_("    [" + ConnectionStatus.mapToName(inBp.pos().pos(), world) + ":" + inBp.portName() + "]")
                              .m_130938_(s -> s.m_131140_(ChatFormatting.DARK_AQUA).m_131162_(true))
                        )
                  );
               }
            );
         ArrayList<Component> result = new ArrayList<>();
         result.add(Component.m_237113_("    Connection Status").m_130940_(ChatFormatting.GOLD));
         result.add(in);
         result.addAll(inputComponents);
         result.add(out);
         result.addAll(outputComponents);
         return result;
      }
   }
}
