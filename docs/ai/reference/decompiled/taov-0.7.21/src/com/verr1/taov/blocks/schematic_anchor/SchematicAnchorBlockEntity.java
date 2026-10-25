package com.verr1.taov.blocks.schematic_anchor;

import com.simibubi.create.content.schematics.SchematicWorld;
import com.simibubi.create.content.schematics.client.SchematicRenderer;
import com.simibubi.create.content.schematics.client.SchematicTransformation;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.taov.TaovClient;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.IInventoryHolder;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.client.ShipSchematicHandler;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.schematic.TaovSchematic;
import com.verr1.taov.foundation.ui.menu.schematic.SchematicAnchorMenu;
import com.verr1.taov.index.TaovMenus;
import com.verr1.taov.util.NbtUtils;
import java.io.IOException;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;

public class SchematicAnchorBlockEntity extends TaovBlockEntityBase implements MenuProvider, IInventoryHolder {
   private final SchematicAnchorInventory inventory = new SchematicAnchorInventory(this);
   private boolean usePreview = false;
   private BlockPos offset = BlockPos.f_121853_;
   private TaovSchematic savedSchematic;
   private SchematicAnchorBlockEntity.Client client;

   public SchematicAnchorBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSaveLoad(this::savedSchematic, this::setSavedSchematic, TaovSchematic.SER, TaovNetKeys.SCHEMATIC_DATA);
      this.panel().registerUnit(TaovNetKeys.MAKE_SCHEMATIC, this::snap);
      this.panel().registerUnit(TaovNetKeys.CLEAR_SCHEMATIC, this::clear);
   }

   @NotNull
   public Component m_5446_() {
      return Component.m_237113_("Schematic Anchor");
   }

   public void snap() {
      this.savedSchematic = this.createSchematic();
   }

   public void clear() {
      this.savedSchematic = TaovSchematic.EMPTY;
   }

   public TaovSchematic savedSchematic() {
      return Optional.ofNullable(this.savedSchematic).orElse(TaovSchematic.EMPTY);
   }

   public void setSavedSchematic(TaovSchematic savedSchematic) {
      this.savedSchematic = savedSchematic;
   }

   private static ListTag createPlaceHolder() {
      ListTag lt = new ListTag();
      lt.add(new CompoundTag());
      return lt;
   }

   public boolean usePreview() {
      return this.usePreview;
   }

   public void setUsePreview(boolean usePreview) {
      this.usePreview = usePreview;
   }

   public void queueSchematicUpdate() {
   }

   public CompoundTag invTag() {
      CompoundTag unzipped = this.inventory.serializeNBT();

      try {
         byte[] bytes = NbtUtils.compressCompoundTag(unzipped);
         CompoundTag tag = new CompoundTag();
         tag.m_128382_("zipped", bytes);
         TaovDebugUtils.LOGGER.info("schematic anchor serialized with size: {}", tag.m_263179_());
         return tag;
      } catch (IOException var4) {
         TaovMod.LOGGER.error("Exception During Schematic Anchor Tag Save: {}", var4.getMessage());
         return new CompoundTag();
      }
   }

   public void loadInvTag(CompoundTag tag) {
      try {
         byte[] bytes = tag.m_128463_("zipped");
         CompoundTag unzipped = NbtUtils.decompressCompoundTag(bytes);
         this.inventory.deserializeNBT(unzipped);
      } catch (IOException var4) {
         TaovMod.LOGGER.error("Exception During Schematic Anchor Tag Load: {}", var4.getMessage());
      }
   }

   public void align() {
      TaovMod.LOGGER.debug("try align");
   }

   public void alignOnClient() {
      this.panel().request(0.0, this.m_58899_(), TaovNetKeys.SCHEMATIC_ALIGN);
   }

   public TaovSchematic createSchematic() {
      ServerShip ship = this.getLoadedServerShip();
      return ship == null ? TaovSchematic.EMPTY : TaovSchematic.create(ship, this.m_58899_(), this.level());
   }

   @Nullable
   public TaovSchematic loadSchematic() {
      return this.savedSchematic;
   }

   private TaovSchematic createForClient() {
      TaovSchematic schematic = this.loadSchematic();
      return schematic == null ? TaovSchematic.EMPTY : schematic;
   }

   private void setAtClient(TaovSchematic schematic) {
      if (this.client != null && schematic != null) {
         this.client.display = schematic;
      }
   }

   public BlockPos offset() {
      return this.offset;
   }

   public void setOffset(BlockPos offset) {
      this.queueUpdate(new NetworkKey[]{TaovNetKeys.SCHEMATIC_OFFSET});
      this.offset = offset;
   }

   public void snapOnClient() {
      this.panel().request(0.0, this.m_58899_(), TaovNetKeys.MAKE_SCHEMATIC);
   }

   public SchematicAnchorBlockEntity.Client client() {
      return this.client;
   }

   public void lazyTickClient() {
      super.lazyTickClient();
      if (this.client != null) {
         this.client.tick();
         this.client.reset();
      }
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeJoinPlayer();
   }

   @Nullable
   public AbstractContainerMenu m_7208_(int id, @NotNull Inventory inv, @NotNull Player player) {
      return new SchematicAnchorMenu((MenuType<?>)TaovMenus.SCHEMATIC_ANCHOR.get(), id, inv, this.inventory);
   }

   public void openScreen(ServerPlayer player) {
      NetworkHooks.openScreen(player, this, buf -> buf.m_130064_(this.m_58899_()));
   }

   @Override
   public IItemHandler inventory() {
      return this.inventory;
   }

   public class Client {
      SchematicRenderer renderer = new SchematicRenderer();
      AABB bound = new AABB(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
      TaovSchematic display = TaovSchematic.EMPTY;

      public BlockPos center() {
         return SchematicAnchorBlockEntity.this.m_58899_().m_121955_(SchematicAnchorBlockEntity.this.offset);
      }

      SchematicTransformation transformation() {
         SchematicTransformation transformation = new SchematicTransformation();
         transformation.init(this.center(), new StructurePlaceSettings(), this.bound());
         return transformation;
      }

      public void tick() {
         if (SchematicAnchorBlockEntity.this.usePreview) {
            TaovClient.SHIP_SCHEMATIC_HANDLER
               .activateObject(
                  SchematicAnchorBlockEntity.this.m_58899_(),
                  new ShipSchematicHandler.SchematicRenderObject(SchematicAnchorBlockEntity.this, this.transformation()),
                  40
               );
         }
      }

      public AABB bound() {
         return this.bound;
      }

      public SchematicRenderer renderer() {
         return this.renderer;
      }

      public void reset() {
         TaovSchematic schematic = this.display;
         if (schematic == null) {
            this.renderer.setActive(false);
         } else {
            this.bound = schematic.computeBounds();
            SchematicWorld w = schematic.createSchematicWorld(Minecraft.m_91087_().f_91073_, BlockPos.f_121853_);
            this.renderer.display(w);
         }
      }
   }
}
