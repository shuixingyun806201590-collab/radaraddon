package com.verr1.controlcraft.utils;

import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.NotNull;

public class MinecraftUtils {
   public static void updateBlockState(@Nullable Level world, BlockPos pos, BlockState newState) {
      Optional.ofNullable(world).ifPresent(w -> w.m_7731_(pos, newState, 3));
   }

   @OnlyIn(Dist.CLIENT)
   @Nullable
   public static Direction lookingAtFaceDirection() {
      return Optional.ofNullable(Minecraft.m_91087_().f_91074_)
         .map(player -> player.m_19907_(5.0, Minecraft.m_91087_().getPartialTick(), false))
         .filter(hitResult -> hitResult.m_6662_() == Type.BLOCK)
         .map(hitResult -> (BlockHitResult)hitResult)
         .<Direction>map(BlockHitResult::m_82434_)
         .orElse(null);
   }

   public static <T extends Comparable<T>> Optional<T> getValueOptional(BlockState state, Property<T> property) {
      return state.m_61138_(property) ? Optional.of((T)state.m_61143_(property)) : Optional.empty();
   }

   @OnlyIn(Dist.CLIENT)
   public static int getPerceivedLightLevel(BlockPos pos) {
      Minecraft mc = Minecraft.m_91087_();
      Level level = mc.f_91073_;
      if (level == null) {
         return 0;
      } else {
         return level.m_45527_(pos) ? level.m_45517_(LightLayer.SKY, pos) : level.m_45524_(pos, 0);
      }
   }

   @OnlyIn(Dist.CLIENT)
   public static void sendClientMessage(String mst) {
      Player p = Minecraft.m_91087_().f_91074_;
      if (p != null) {
         p.m_213846_(Component.m_237113_(mst));
      }
   }

   @OnlyIn(Dist.CLIENT)
   @Nullable
   public static BlockEntity lookingAt() {
      Minecraft mc = Minecraft.m_91087_();
      return Optional.ofNullable(mc.f_91074_)
         .map(player -> player.m_19907_(5.0, mc.getPartialTick(), false))
         .filter(BlockHitResult.class::isInstance)
         .map(BlockHitResult.class::cast)
         .<BlockPos>map(BlockHitResult::m_82425_)
         .flatMap(p -> Optional.ofNullable(mc.f_91073_).map(level -> level.m_7702_(p)))
         .orElse(null);
   }

   @OnlyIn(Dist.CLIENT)
   @Nullable
   public static BlockPos lookingAtPos() {
      Minecraft mc = Minecraft.m_91087_();
      return Optional.ofNullable(mc.f_91077_)
         .filter(BlockHitResult.class::isInstance)
         .map(BlockHitResult.class::cast)
         .<BlockPos>map(BlockHitResult::m_82425_)
         .orElse(null);
   }

   @OnlyIn(Dist.CLIENT)
   @Nullable
   public static Vec3 lookingAtVec() {
      Minecraft mc = Minecraft.m_91087_();
      return Optional.ofNullable(mc.f_91077_)
         .filter(BlockHitResult.class::isInstance)
         .map(BlockHitResult.class::cast)
         .<Vec3>map(HitResult::m_82450_)
         .orElse(null);
   }

   @OnlyIn(Dist.CLIENT)
   public static <T extends Descriptive<?>> int maxLength(List<T> descriptive) {
      AtomicInteger maxLen = new AtomicInteger(0);
      descriptive.forEach(c -> {
         int len = Minecraft.m_91087_().f_91062_.m_92852_(c.asComponent().m_6881_().m_130938_(Converter::optionStyle));
         if (len > maxLen.get()) {
            maxLen.set(len);
         }
      });
      return maxLen.get();
   }

   @OnlyIn(Dist.CLIENT)
   public static <T extends Descriptive<?>> int maxLength(T... descriptive) {
      return maxLength(Arrays.asList(descriptive));
   }

   @OnlyIn(Dist.CLIENT)
   public static <T extends Descriptive<?>> int maxLength(UnaryOperator<Style> style, List<T> descriptive) {
      AtomicInteger maxLen = new AtomicInteger(0);
      descriptive.forEach(c -> {
         int len = Minecraft.m_91087_().f_91062_.m_92852_(c.asComponent().m_6881_().m_130938_(style));
         if (len > maxLen.get()) {
            maxLen.set(len);
         }
      });
      return maxLen.get();
   }

   public static boolean _isChunkInRange(int x1, int z1, int x2, int z2, int viewDistance) {
      return new ChunkPos(x1, z1).m_45594_(new ChunkPos(x2, z2)) <= viewDistance + 1;
   }

   @OnlyIn(Dist.CLIENT)
   public static <T extends Descriptive<?>> int maxLength(UnaryOperator<Style> style, T... descriptive) {
      return maxLength(style, Arrays.asList(descriptive));
   }

   @OnlyIn(Dist.CLIENT)
   public static int maxTitleLength(List<String> descriptive) {
      AtomicInteger maxLen = new AtomicInteger(0);
      descriptive.forEach(c -> {
         int len = Minecraft.m_91087_().f_91062_.m_92852_(Component.m_237113_(c).m_130938_(Converter::titleStyle));
         if (len > maxLen.get()) {
            maxLen.set(len);
         }
      });
      return maxLen.get();
   }

   @OnlyIn(Dist.CLIENT)
   public static <T> Optional<T> getBlockEntityAt(@NotNull BlockPos pos, Class<T> clazz) {
      return Optional.ofNullable(Minecraft.m_91087_().f_91073_).map(world -> world.getExistingBlockEntity(pos)).filter(clazz::isInstance).map(clazz::cast);
   }

   public static Direction getVerticalDirectionSimple(Direction facing) {
      return facing.m_122434_() != Axis.Y ? Direction.UP : Direction.NORTH;
   }

   public static Vec3 toVec3(Vec3i vec3i) {
      return new Vec3((double)vec3i.m_123341_(), (double)vec3i.m_123342_(), (double)vec3i.m_123343_());
   }

   public static Direction getVerticalDirection(BlockState state) {
      if (state.m_61138_(BlockStateProperties.f_61372_) && state.m_61138_(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE)) {
         Direction facing = (Direction)state.m_61143_(BlockStateProperties.f_61372_);
         Boolean align = (Boolean)state.m_61143_(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
         if (facing.m_122434_() != Axis.X) {
            if (align) {
               return Direction.EAST;
            } else {
               return facing.m_122434_() == Axis.Y ? Direction.SOUTH : Direction.UP;
            }
         } else {
            return align ? Direction.UP : Direction.SOUTH;
         }
      } else {
         return Direction.UP;
      }
   }

   public static List<Entity> getLivingEntities(Vec3 center, double radius, @NotNull Level level) {
      return level.m_6249_(
         (Entity)null,
         new AABB(
            center.f_82479_ - radius,
            center.f_82480_ - radius,
            center.f_82481_ - radius,
            center.f_82479_ + radius,
            center.f_82480_ + radius,
            center.f_82481_ + radius
         ),
         LivingEntity.class::isInstance
      );
   }

   public static List<Entity> getMobs(Vec3 center, double radius, @NotNull Level level) {
      return level.m_6249_(
         (Entity)null,
         new AABB(
            center.f_82479_ - radius,
            center.f_82480_ - radius,
            center.f_82481_ - radius,
            center.f_82479_ + radius,
            center.f_82480_ + radius,
            center.f_82481_ + radius
         ),
         entity -> entity instanceof Monster || entity instanceof FlyingMob
      );
   }

   public static void broadcastMessage(Component message) {
      MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
      if (server != null) {
         server.m_6846_().m_11314_().forEach(p -> p.m_213846_(message));
      }
   }

   public static void broadcastMessage(Component message, Vec3 position, double radius) {
      MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
      if (server != null) {
         server.m_6846_().m_11314_().stream().filter(p -> p.m_20182_().m_82554_(position) < radius).forEach(p -> p.m_213846_(message));
      }
   }

   public static void spawnParticleAt(Vec3 position, ParticleOptions opt) {
      MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
      if (server != null) {
         server.m_129785_().forEach(lvl -> lvl.m_8767_(opt, position.f_82479_, position.f_82480_, position.f_82481_, 1, 0.0, 0.0, 0.0, 0.0));
      }
   }

   public static void playSoundAt(Vec3 position, SoundEvent soundEvent, float volume, float pitch) {
      MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
      if (server != null) {
         server.m_129785_()
            .forEach(lvl -> lvl.m_6263_(null, position.f_82479_, position.f_82480_, position.f_82481_, soundEvent, SoundSource.PLAYERS, volume, pitch));
      }
   }

   public static void broadcastMessageAsBook(List<Component> lines) {
      ItemStack book = new ItemStack(Items.f_42615_);
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("title", "自定义书籍");
      tag.m_128359_("author", "你的名字");
      ListTag pages = new ListTag();
      int maxLinesPerPage = 14;

      for (int i = 0; i < lines.size(); i += maxLinesPerPage) {
         int end = Math.min(i + maxLinesPerPage, lines.size());
         List<Component> pageLines = lines.subList(i, end);
         StringBuilder pageContent = new StringBuilder();

         for (Component line : pageLines) {
            pageContent.append(line.getString()).append("\n");
         }

         if (!pageContent.isEmpty()) {
            pageContent.setLength(pageContent.length() - 1);
         }

         String pageJson = "{\"text\":\"" + pageContent.toString().replace("\"", "\\\"") + "\"}";
         pages.add(StringTag.m_129297_(pageJson));
      }

      tag.m_128365_("pages", pages);
      tag.m_128379_("resolved", true);
      book.m_41751_(tag);
   }

   public static void giveItemToAll(ItemStack stack) {
      getAllPlayers().forEach(p -> p.m_36176_(stack.m_41777_(), false));
   }

   public static List<ServerPlayer> getAllPlayers() {
      MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
      return server == null ? List.of() : server.m_6846_().m_11314_();
   }

   public static void broadcastMessage(String message) {
      broadcastMessage(Component.m_237113_(message));
   }

   public static void broadcastMessage(String message, Vec3 position, double radius) {
      broadcastMessage(Component.m_237113_(message), position, radius);
   }
}
