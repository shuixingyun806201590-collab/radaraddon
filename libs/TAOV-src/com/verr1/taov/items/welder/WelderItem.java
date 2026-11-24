package com.verr1.taov.items.welder;

import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.CreateClient;
import com.simibubi.create.foundation.utility.Color;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.schematic_anchor.SchematicAnchorBlockEntity;
import com.verr1.taov.foundation.schematic.TaovSchematic;
import com.verr1.taov.foundation.vs.attachments.BlockNetwork;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.shao.shaolib.api.LodRaycasts;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class WelderItem extends Item {
   public WelderItem(Properties properties) {
      super(properties);
   }

   @NotNull
   public UseAnim m_6164_(@NotNull ItemStack p_41452_) {
      return UseAnim.SPYGLASS;
   }

   @NotNull
   public InteractionResultHolder<ItemStack> m_7203_(@NotNull Level world, @NotNull Player player, @NotNull InteractionHand hand) {
      ItemStack stack = player.m_21120_(hand);
      boolean cd = player.m_36335_().m_41519_(stack.m_41720_());
      if (cd) {
         return InteractionResultHolder.m_19098_(stack);
      } else {
         Vec3 start = player.m_146892_();
         Vec3 rayStart = start.m_82520_(0.0, -0.5, 0.0);
         Vec3 look = player.m_20252_(1.0F);
         Vec3 end = start.m_82549_(look.m_82490_(15.0));
         start.m_82549_(player.m_20184_().m_82490_(0.33));
         end.m_82549_(player.m_20184_().m_82490_(0.33));
         boolean transform = world.f_46443_;
         BlockHitResult hit = LodRaycasts.clipOnlyShips(world, start, end, transform, $ -> true);
         int cooldown = 0;
         double cooldownModifier = player.m_7500_() ? 0.0 : 1.0;
         if (world.f_46443_) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                  if (hit.m_6662_() == Type.BLOCK) {
                     CreateClient.OUTLINER.showLine("client_welding_torch_line", rayStart, hit.m_82450_()).lineWidth(0.0625F).colored(Color.SPRING_GREEN);
                  }
               });
         } else {
            ServerPlayer splayer = (ServerPlayer)player;
            if (hit.m_6662_() == Type.BLOCK) {
               splayer.m_9236_()
                  .m_5594_(player, BlockPos.m_274446_(hit.m_82450_()), AllSoundEvents.WRENCH_ROTATE.getMainEvent(), SoundSource.BLOCKS, 100.0F, 40.0F);
               BlockPos pos = hit.m_82425_();
               ServerShip ship = VSGameUtilsKt.getShipManagingPos(splayer.m_284548_(), pos);
               if (ship != null) {
                  Optional<WelderItem.SchematicQuery> schematicOpt = getSchematicOptional(ship);
                  WelderItem.SchematicQuery schematic_center = schematicOpt.orElse(null);
                  if (schematic_center == null) {
                     return InteractionResultHolder.m_19090_(stack);
                  }

                  TaovSchematic schematic = schematic_center.schematic();
                  BlockPos anchorPos = schematic_center.anchorPos();
                  Vec3i offset = schematic_center.offset();
                  if (schematic == null || anchorPos == null) {
                     TaovMod.LOGGER.error(".How can schematic or anchorPos be null here?");
                     return InteractionResultHolder.m_19090_(stack);
                  }

                  BlockPos realAnchor = anchorPos.m_121955_(offset);
                  List<Pair<BlockPos, TaovSchematic.BlockItemResult>> list = schematic.blocksWithFilter(p -> true, pos.m_121996_(realAnchor), 2);
                  WelderItem.WeldResult result = WelderRule.doWelderRepairment(list, splayer, new RepairContext(realAnchor, schematic.center()));
                  cooldown = Math.max(result.blocksRepaired * 4, 40);
                  if (!splayer.m_7500_()) {
                     stack.m_41622_(result.blocksRepaired, player, p -> p.m_21190_(hand));
                  }
               }
            }
         }

         player.m_36335_().m_41524_(stack.m_41720_(), (int)((double)cooldown * cooldownModifier));
         return InteractionResultHolder.m_19090_(stack);
      }
   }

   public static List<Pair<BlockPos, TaovSchematic.BlockItemResult>> collectRepairment(
      ServerShip ship, BlockPos position, int radius, Predicate<Pair<BlockPos, BlockState>> filter
   ) {
      Optional<WelderItem.SchematicQuery> schematicOpt = getSchematicOptional(ship);
      WelderItem.SchematicQuery schematic_center = schematicOpt.orElse(null);
      if (schematic_center == null) {
         return List.of();
      } else {
         TaovSchematic schematic = schematic_center.schematic();
         BlockPos anchorPos = schematic_center.anchorPos();
         Vec3i offset = schematic_center.offset();
         if (schematic != null && anchorPos != null) {
            return schematic.blocksWithFilter(filter, position.m_121996_(anchorPos.m_121955_(offset)), radius);
         } else {
            TaovMod.LOGGER.error("How can schematic or anchorPos be null here?");
            return List.of();
         }
      }
   }

   public static Optional<WelderItem.SchematicQuery> getSchematicOptional(ServerShip ship) {
      AtomicReference<TaovSchematic> schematicRef = new AtomicReference<>(null);
      AtomicReference<BlockPos> anchorPosRef = new AtomicReference<>(null);
      AtomicReference<BlockPos> offsetRef = new AtomicReference<>(null);
      BlockNetwork.getOptional(ship).ifPresent(n -> n.forAnyObject(SchematicAnchorBlockEntity.class, be -> {
            schematicRef.set(be.loadSchematic());
            anchorPosRef.set(be.m_58899_());
            offsetRef.set(be.offset());
         }));
      return Optional.of(new WelderItem.SchematicQuery(schematicRef.get(), anchorPosRef.get(), (Vec3i)offsetRef.get()));
   }

   public boolean m_6777_(@NotNull BlockState p_41441_, @NotNull Level p_41442_, @NotNull BlockPos p_41443_, @NotNull Player p_41444_) {
      return false;
   }

   public static record SchematicQuery(TaovSchematic schematic, BlockPos anchorPos, Vec3i offset) {
   }

   public static record WeldResult(int blocksRepaired) {
   }
}
