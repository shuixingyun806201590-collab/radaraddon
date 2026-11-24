package com.verr1.taov.foundation.ui.menu.schematic;

import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.verr1.controlcraft.ControlCraftClient;
import com.verr1.controlcraft.content.gui.layouts.NetworkUIPort;
import com.verr1.controlcraft.content.gui.layouts.element.general.BooleanUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.executor.executables.ConditionExecutable;
import com.verr1.controlcraft.foundation.executor.executables.ConditionExecutable.builder;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.taov.blocks.schematic_anchor.SchematicAnchorBlockEntity;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.ui.TaovUIContents;
import com.verr1.taov.foundation.ui.element.BlockPosUIField;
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

public class SchematicAnchorScreen extends AbstractSimiContainerScreen<SchematicAnchorMenu> {
   private final IconButton snap = (IconButton)new IconButton(0, 0, AllIcons.I_CONFIRM).withCallback(this::snap);
   private final IconButton align = (IconButton)new IconButton(0, 0, AllIcons.I_SCHEMATIC).withCallback(this::align);
   private final GridLayout schematicLayout = new GridLayout();
   private final BlockPosUIField offset;
   private final BooleanUIField usePreview;
   private final IconButton confirmOffset = (IconButton)new IconButton(0, 0, AllIcons.I_CONFIRM).withCallback(this::applyData);
   private final GridLayout dataLayout = new GridLayout();
   private final List<TypedUIPort<?>> ports;

   public SchematicAnchorScreen(SchematicAnchorMenu container, Inventory inv, Component title) {
      super(container, inv, title);
      this.offset = new BlockPosUIField(((SchematicAnchorMenu)this.f_97732_).position, TaovNetKeys.SCHEMATIC_OFFSET, UIContents.SELF_OFFSET, 25);
      this.usePreview = new BooleanUIField(((SchematicAnchorMenu)this.f_97732_).position, TaovNetKeys.SYNC_1, TaovUIContents.ENABLED);
      this.ports = List.of(this.offset, this.usePreview);
   }

   protected void m_7856_() {
      super.m_7856_();
      this.ports.forEach(NetworkUIPort::onScreenInit);
      this.dataLayout.m_264379_(this.offset.layout(), 0, 0);
      this.dataLayout.m_264379_(this.confirmOffset, 1, 1);
      this.dataLayout.m_264379_(this.usePreview.layout(), 0, 1);
      this.dataLayout.m_267749_(4).m_267750_(4);
      this.schematicLayout.m_264379_(this.snap, 0, 0);
      this.schematicLayout.m_264379_(this.align, 0, 1);
      this.schematicLayout.m_267749_(4);
      this.dataLayout.m_252865_(this.f_97735_);
      this.dataLayout.m_253211_(this.f_97736_ + 30);
      this.schematicLayout.m_252865_(this.f_97735_ + 100);
      this.schematicLayout.m_253211_(this.f_97736_ + 4);
      this.dataLayout.m_264036_();
      this.schematicLayout.m_264036_();
      this.dataLayout.m_264134_(x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      });
      this.schematicLayout.m_264134_(x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      });
      this.requestData();
   }

   protected NetworkKey[] keys() {
      return this.ports.stream().map(TypedUIPort::key).toArray(NetworkKey[]::new);
   }

   protected void readAllToLayout() {
      this.ports.forEach(NetworkUIPort::readToLayout);
   }

   protected void writeAllFromLayout() {
      this.ports.forEach(NetworkUIPort::writeFromLayout);
   }

   public void requestData() {
      this.blockEntity()
         .ifPresent(
            be -> {
               be.handler().request(this.keys());
               ConditionExecutable task = new builder(this::readAllToLayout)
                  .withCondition(() -> !be.handler().isAnyDirty(this.keys()))
                  .withExpirationTicks(40)
                  .build();
               ControlCraftClient.CLIENT_EXECUTOR.execute(task);
            }
         );
   }

   public void applyData() {
      this.blockEntity().ifPresent(be -> {
         this.writeAllFromLayout();
         be.handler().syncToServer(this.keys());
         this.requestData();
      });
   }

   public Optional<SchematicAnchorBlockEntity> blockEntity() {
      BlockPos position = ((SchematicAnchorMenu)this.f_97732_).position;
      return position == null
         ? Optional.empty()
         : BlockEntityGetter.getLevelBlockEntityAt(Minecraft.m_91087_().f_91073_, position, SchematicAnchorBlockEntity.class);
   }

   public void align() {
      this.blockEntity().ifPresent(SchematicAnchorBlockEntity::alignOnClient);
      this.requestData();
   }

   public void snap() {
      this.blockEntity().ifPresent(SchematicAnchorBlockEntity::snapOnClient);
      this.requestData();
   }

   protected void m_7286_(@NotNull GuiGraphics graphics, float partialTicks, int mouseX, int mouseY) {
      int invX = this.getLeftOfCentered(AllGuiTextures.PLAYER_INVENTORY.width);
      int invY = this.f_97736_ + 60 + 4;
      this.renderPlayerInventory(graphics, invX, invY);
   }
}
