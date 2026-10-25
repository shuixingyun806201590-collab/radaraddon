package com.verr1.taov.foundation.ui.menu.reloader;

import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.verr1.controlcraft.ControlCraftClient;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.NetworkUIPort;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.OptionUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.executor.executables.ConditionExecutable;
import com.verr1.controlcraft.foundation.executor.executables.ConditionExecutable.builder;
import com.verr1.taov.blocks.loader.ReloadLoaderBlockEntity;
import com.verr1.taov.blocks.loader.ReloaderMode;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.ui.TaovUIContents;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.NotNull;

public class ReloadLoaderScreen extends AbstractSimiContainerScreen<ReloadLoaderMenu> {
   private static final int ENERGY_BAR_X = 16;
   private static final int ENERGY_BAR_Y = 26;
   private static final int ENERGY_BAR_WIDTH = 144;
   private static final int ENERGY_BAR_HEIGHT = 10;
   private final OptionUIField<ReloaderMode> sourceMode;
   private final OptionUIField<ReloaderMode> destinationMode;
   private final List<TypedUIPort<?>> ports;
   private GridLayout configLayout;
   private IconButton confirmMode;
   private int syncCooldown = 0;

   public ReloadLoaderScreen(ReloadLoaderMenu container, Inventory inv, Component title) {
      super(container, inv, title);
      BlockPos boundPos = ((ReloadLoaderMenu)this.f_97732_).position == null ? BlockPos.f_121853_ : ((ReloadLoaderMenu)this.f_97732_).position;
      this.sourceMode = new OptionUIField(
         boundPos, TaovNetKeys.RELOAD_SOURCE_MODE, ReloaderMode.class, Converter.convert(TaovUIContents.RELOAD_SOURCE_MODE, Converter::titleStyle)
      );
      this.destinationMode = new OptionUIField(
         boundPos, TaovNetKeys.RELOAD_DESTINATION_MODE, ReloaderMode.class, Converter.convert(TaovUIContents.RELOAD_DESTINATION_MODE, Converter::titleStyle)
      );
      this.ports = List.of(this.sourceMode, this.destinationMode);
      this.f_97726_ = 176;
      this.f_97727_ = 192;
   }

   protected void m_7856_() {
      super.m_7856_();
      this.ports.forEach(NetworkUIPort::onScreenInit);
      Converter.alignLabel(new TitleLabelProvider[]{this.sourceMode, this.destinationMode});
      this.configLayout = new GridLayout();
      this.configLayout.m_264379_(this.sourceMode.layout(), 0, 0);
      this.configLayout.m_264379_(this.destinationMode.layout(), 1, 0);
      this.configLayout.m_267749_(6).m_267750_(6);
      this.configLayout.m_252865_(this.f_97735_ + 18);
      this.configLayout.m_253211_(this.f_97736_ + 43);
      this.configLayout.m_264036_();
      this.configLayout.m_264134_(x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      });
      this.confirmMode = (IconButton)new IconButton(this.f_97735_ + this.f_97726_ - 28, this.f_97736_ + 72, AllIcons.I_CONFIRM).withCallback(this::applyData);
      this.m_142416_(this.confirmMode);
      this.requestData();
   }

   protected void m_181908_() {
      super.m_181908_();
      if (this.syncCooldown > 0) {
         this.syncCooldown--;
      } else {
         this.syncCooldown = 20;
      }
   }

   protected void m_7286_(@NotNull GuiGraphics graphics, float partialTicks, int mouseX, int mouseY) {
      graphics.m_280509_(this.f_97735_, this.f_97736_, this.f_97735_ + this.f_97726_, this.f_97736_ + this.f_97727_, -804252904);
      graphics.m_280509_(this.f_97735_ + 4, this.f_97736_ + 4, this.f_97735_ + this.f_97726_ - 4, this.f_97736_ + 92, -15065048);
      graphics.m_280509_(this.f_97735_ + 4, this.f_97736_ + 96, this.f_97735_ + this.f_97726_ - 4, this.f_97736_ + this.f_97727_ - 4, -15460323);
      int stored = this.storedEnergy();
      int capacity = this.capacity();
      float ratio = capacity <= 0 ? 0.0F : Math.min(1.0F, (float)stored / (float)capacity);
      int fillWidth = Math.round(ratio * 144.0F);
      Component energyText = Component.m_237113_(stored + " / " + capacity + " FE");
      graphics.m_280509_(this.f_97735_ + 16, this.f_97736_ + 26, this.f_97735_ + 16 + 144, this.f_97736_ + 26 + 10, -15986924);
      graphics.m_280509_(this.f_97735_ + 16 + 1, this.f_97736_ + 26 + 1, this.f_97735_ + 16 + 144 - 1, this.f_97736_ + 26 + 10 - 1, -14406861);
      if (fillWidth > 0) {
         graphics.m_280509_(this.f_97735_ + 16 + 1, this.f_97736_ + 26 + 1, this.f_97735_ + 16 + fillWidth - 1, this.f_97736_ + 26 + 10 - 1, -10103682);
      }

      int slotLeft = this.f_97735_ + 16 - 1;
      int slotTop = this.f_97736_ + 60 - 1;
      graphics.m_280509_(slotLeft, slotTop, slotLeft + 18, slotTop + 18, -13880517);
      graphics.m_280509_(slotLeft + 1, slotTop + 1, slotLeft + 17, slotTop + 17, -15723495);
      this.renderPlayerInventory(graphics, this.f_97735_ + 1, this.f_97736_ + 98);
      graphics.m_280614_(this.f_96547_, Component.m_237113_("Reload Loader"), this.f_97735_ + 8, this.f_97736_ + 8, 15199991, false);
      graphics.m_280614_(this.f_96547_, energyText, this.f_97735_ + this.f_97726_ - 8 - this.f_96547_.m_92852_(energyText), this.f_97736_ + 8, 12568786, false);
      graphics.m_280614_(this.f_96547_, Component.m_237113_("Energy"), this.f_97735_ + 16, this.f_97736_ + 48, 12568786, false);
   }

   private NetworkKey[] modeKeys() {
      return this.ports.stream().map(TypedUIPort::key).toArray(NetworkKey[]::new);
   }

   private NetworkKey[] requestKeys() {
      return new NetworkKey[]{TaovNetKeys.RELOAD_SOURCE_MODE, TaovNetKeys.RELOAD_DESTINATION_MODE, TaovNetKeys.RELOAD_ENERGY};
   }

   private void readAllToLayout() {
      this.ports.forEach(NetworkUIPort::readToLayout);
   }

   private void writeAllFromLayout() {
      this.ports.forEach(NetworkUIPort::writeFromLayout);
   }

   private void requestData() {
      this.blockEntity()
         .ifPresent(
            be -> {
               be.handler().request(this.requestKeys());
               ConditionExecutable task = new builder(this::readAllToLayout)
                  .withCondition(() -> !be.handler().isAnyDirty(this.requestKeys()))
                  .withExpirationTicks(20)
                  .build();
               ControlCraftClient.CLIENT_EXECUTOR.execute(task);
            }
         );
   }

   private void applyData() {
      this.blockEntity().ifPresent(be -> {
         this.writeAllFromLayout();
         be.handler().syncToServer(this.modeKeys());
         this.requestData();
      });
   }

   private Optional<ReloadLoaderBlockEntity> blockEntity() {
      BlockPos position = ((ReloadLoaderMenu)this.f_97732_).position;
      return position == null
         ? Optional.empty()
         : BlockEntityGetter.getLevelBlockEntityAt(Minecraft.m_91087_().f_91073_, position, ReloadLoaderBlockEntity.class);
   }

   private int storedEnergy() {
      return this.blockEntity().map(ReloadLoaderBlockEntity::storedEnergy).orElse(0);
   }

   private int capacity() {
      return this.blockEntity().map(ReloadLoaderBlockEntity::capacity).orElse(0);
   }
}
