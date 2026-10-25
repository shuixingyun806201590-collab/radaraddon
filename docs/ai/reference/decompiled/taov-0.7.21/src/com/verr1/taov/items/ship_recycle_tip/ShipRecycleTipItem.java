package com.verr1.taov.items.ship_recycle_tip;

import com.simibubi.create.AllEntityTypes;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.foundation.item.TooltipHelper;
import com.simibubi.create.foundation.item.TooltipHelper.Palette;
import com.simibubi.create.foundation.utility.NBTHelper;
import com.simibubi.create.foundation.utility.RegisteredObjects;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Map.Entry;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams.Builder;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import org.joml.primitives.AABBic;
import org.slf4j.Logger;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class ShipRecycleTipItem extends Item {
   ServerShip ship = null;
   Logger LOGGER;

   public ShipRecycleTipItem(Properties properties) {
      super(properties);
      this.LOGGER = TaovMod.LOGGER;
   }

   @NotNull
   public InteractionResult m_6225_(UseOnContext context) {
      Level level = context.m_43725_();
      Player player = context.m_43723_();
      if (!level.m_5776_()) {
         ServerLevel serverLevel = (ServerLevel)level;
         this.ship = this.getServerShipOn(serverLevel, context.m_8083_());
         if (this.ship == null) {
            return InteractionResult.PASS;
         } else {
            long shipID = this.ship.getId();
            if (AIServer.MANAGER.isAI(shipID)) {
               player.m_6469_(serverLevel.m_269111_().m_269425_(), 15.0F);
               return InteractionResult.PASS;
            } else {
               String playerKey = TaovTeamUtils.getPlayerDataKey((ServerPlayer)player);
               TaovTeamShipsStorage shipsStorage = TaovTeamShipsStorage.get(serverLevel);
               TaovTeamShipsData shipData = shipsStorage.get(shipID);
               if (shipData != null && !shipData.teamId.equals(playerKey)) {
                  player.m_213846_(Component.m_237115_("message.taov_core.ship_recycle_tip.other_team"));
                  return InteractionResult.PASS;
               } else {
                  String shipSlug = this.ship.getSlug();
                  AABBic shipAABB = this.ship.getShipAABB();
                  Vector3dc shipPos = this.ship.getTransform().getPositionInWorld();
                  if (shipAABB == null) {
                     return InteractionResult.PASS;
                  } else {
                     Vec3i minPoint = new Vec3i(shipAABB.minX(), shipAABB.minY(), shipAABB.minZ());
                     Vec3i maxPoint = new Vec3i(shipAABB.maxX(), shipAABB.maxY(), shipAABB.maxZ());
                     BoundingBox bb = BoundingBox.m_162375_(minPoint, maxPoint);
                     int shipSize = (bb.m_71056_() - 1) * (bb.m_71057_() - 1) * (bb.m_71058_() - 1);
                     double shipMass = this.ship.getInertiaData().getMass();
                     BlockPos origin = new BlockPos(bb.m_162395_(), bb.m_162396_(), bb.m_162398_());
                     BlockPos bounds = new BlockPos(bb.m_71056_(), bb.m_71057_(), bb.m_71058_());
                     StructureTemplate structure = new StructureTemplate();
                     structure.m_163802_(level, origin, bounds, true, Blocks.f_50016_);
                     Map<Block, Integer> blockList = countBlocksInTemplate(structure);
                     ServerShipWorldCore shipWorldCore = VSGameUtilsKt.getShipObjectWorld(serverLevel);
                     shipWorldCore.deleteShip(this.ship);
                     if (shipData != null) {
                        TaovWorldStatsStorage.get(serverLevel)
                           .addNews(
                              NewsEntry.shipRetire(shipData.teamId, shipData.displayName, (double)(level.m_46467_() - shipData.serviceTime) / 72000.0),
                              1.0,
                              0.0
                           );
                     }

                     shipsStorage.remove(shipID);
                     this.dropBlockList(serverLevel, shipPos, blockList);
                     if (player != null) {
                        player.m_36335_().m_41524_(this, 400);
                        AllSoundEvents.WRENCH_REMOVE.playOnServer(serverLevel, new Vec3i((int)shipPos.x(), (int)shipPos.y(), (int)shipPos.z()));
                        this.LOGGER.info("Warship Arise Ship Delete Record: " + player + " Removed ShipID: " + shipID + " at: " + shipPos);
                        Component msg = Component.m_237110_("warshiparise.ship_recycle_tip.delete_msg", new Object[]{player.m_7755_(), shipSlug});

                        for (ServerPlayer players : serverLevel.m_7654_().m_6846_().m_11314_()) {
                           players.m_213846_(msg);
                        }

                        if (!player.m_7500_() && shipSize > 16) {
                           context.m_43722_().m_41774_(1);
                        }
                     }

                     return super.m_6225_(context);
                  }
               }
            }
         }
      } else {
         return InteractionResult.PASS;
      }
   }

   public static void replaceStructureVoidWithAir(CompoundTag nbt) {
      String air = RegisteredObjects.getKeyOrThrow(Blocks.f_50016_).toString();
      String structureVoid = RegisteredObjects.getKeyOrThrow(Blocks.f_50454_).toString();
      NBTHelper.iterateCompoundList(nbt.m_128437_("palette", 10), c -> {
         if (c.m_128441_("Name") && c.m_128461_("Name").equals(structureVoid)) {
            c.m_128359_("Name", air);
         }
      });
   }

   public static void clampGlueBoxes(Level level, AABB aabb, CompoundTag nbt) {
      ListTag listtag = nbt.m_128437_("entities", 10).m_6426_();
      Iterator<Tag> iterator = listtag.iterator();

      while (iterator.hasNext()) {
         Tag tag = iterator.next();
         if (tag instanceof CompoundTag) {
            CompoundTag compoundtag = (CompoundTag)tag;
            if (compoundtag.m_128441_("nbt") && new ResourceLocation(compoundtag.m_128469_("nbt").m_128461_("id")).equals(AllEntityTypes.SUPER_GLUE.getId())) {
               iterator.remove();
            }
         }
      }

      for (SuperGlueEntity entity : SuperGlueEntity.collectCropped(level, aabb)) {
         Vec3 vec3 = new Vec3(entity.m_20185_() - aabb.f_82288_, entity.m_20186_() - aabb.f_82289_, entity.m_20189_() - aabb.f_82290_);
         CompoundTag compoundtag = new CompoundTag();
         entity.m_20223_(compoundtag);
         BlockPos blockpos = BlockPos.m_274446_(vec3);
         CompoundTag entityTag = new CompoundTag();
         entityTag.m_128365_("pos", newDoubleList(vec3.f_82479_, vec3.f_82480_, vec3.f_82481_));
         entityTag.m_128365_("blockPos", newIntegerList(blockpos.m_123341_(), blockpos.m_123342_(), blockpos.m_123343_()));
         entityTag.m_128365_("nbt", compoundtag.m_6426_());
         listtag.add(entityTag);
      }

      nbt.m_128365_("entities", listtag);
   }

   private static ListTag newIntegerList(int... pValues) {
      ListTag listtag = new ListTag();

      for (int i : pValues) {
         listtag.add(IntTag.m_128679_(i));
      }

      return listtag;
   }

   private static ListTag newDoubleList(double... pValues) {
      ListTag listtag = new ListTag();

      for (double d0 : pValues) {
         listtag.add(DoubleTag.m_128500_(d0));
      }

      return listtag;
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      Palette palette = Palette.STANDARD_CREATE;
      String key1 = stack.m_41778_() + ".tooltip";
      tooltip.addAll(TooltipHelper.cutStringTextComponent(I18n.m_118938_(key1, new Object[0]), palette.primary(), palette.highlight(), 1));
      super.m_7373_(stack, level, tooltip, flag);
   }

   public static Map<Block, Integer> countBlocksInTemplate(StructureTemplate template) {
      CompoundTag nbt = template.m_74618_(new CompoundTag());
      ListTag paletteTag = nbt.m_128437_("palette", 10);
      ListTag blocksTag = nbt.m_128437_("blocks", 10);
      Map<Block, Integer> counts = new HashMap<>();

      for (Tag tag : blocksTag) {
         CompoundTag blockTag = (CompoundTag)tag;
         int stateIndex = blockTag.m_128451_("state");
         CompoundTag stateNbt = paletteTag.m_128728_(stateIndex);
         ResourceLocation id = new ResourceLocation(stateNbt.m_128461_("Name"));
         Block block = (Block)BuiltInRegistries.f_256975_.m_7745_(id);
         if (block != Blocks.f_50016_ && block != Blocks.f_50454_) {
            counts.merge(block, 1, Integer::sum);
         }
      }

      return counts;
   }

   protected void dropBlockList(ServerLevel level, Vector3dc pos, Map<Block, Integer> blockList) {
      int size = blockList.size();
      double chance = Math.max(0.05, Math.min(0.8, 600.0 / (double)(size + 600)));

      for (Entry<Block, Integer> entry : blockList.entrySet()) {
         if (!(Math.random() < chance)) {
            Block block = entry.getKey();
            int count = entry.getValue();

            for (ItemStack stack : getDropsContents(level, block.m_49966_(), null)) {
               stack.m_41764_(count);
               ItemEntity item = new ItemEntity(level, pos.x(), pos.y(), pos.z(), stack.m_41777_());
               item.m_20334_(level.f_46441_.m_188583_() * 0.05, level.f_46441_.m_188583_() * 0.1 + 0.1, level.f_46441_.m_188583_() * 0.05);
               level.m_7967_(item);
            }
         }
      }
   }

   public static List<ItemStack> getDropsContents(ServerLevel level, BlockState state, @javax.annotation.Nullable BlockEntity be) {
      Builder builder = new Builder(level)
         .m_287286_(LootContextParams.f_81460_, Vec3.f_82478_)
         .m_287286_(LootContextParams.f_81461_, state)
         .m_287289_(LootContextParams.f_81462_, be)
         .m_287286_(LootContextParams.f_81463_, new ItemStack(Items.f_42390_));

      try {
         return state.m_287290_(builder);
      } catch (NoSuchElementException var5) {
         return List.of(new ItemStack(state.m_60734_()));
      }
   }

   @javax.annotation.Nullable
   protected Ship getShipOn(Level level, BlockPos pos) {
      return ValkyrienSkies.getShipManagingBlock(level, pos);
   }

   @javax.annotation.Nullable
   public ServerShip getServerShipOn(ServerLevel level, BlockPos pos) {
      if (level.f_46443_) {
         return null;
      } else {
         ServerShip ship = VSGameUtilsKt.getShipObjectManagingPos(level, pos);
         return ship;
      }
   }
}
