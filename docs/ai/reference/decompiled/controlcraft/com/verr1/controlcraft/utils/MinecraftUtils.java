/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock
 *  javax.annotation.Nullable
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.multiplayer.ClientLevel
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.core.Vec3i
 *  net.minecraft.core.particles.ParticleOptions
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.ListTag
 *  net.minecraft.nbt.StringTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.FormattedText
 *  net.minecraft.network.chat.Style
 *  net.minecraft.server.MinecraftServer
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.sounds.SoundEvent
 *  net.minecraft.sounds.SoundSource
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.entity.FlyingMob
 *  net.minecraft.world.entity.LivingEntity
 *  net.minecraft.world.entity.monster.Monster
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.item.Items
 *  net.minecraft.world.level.ChunkPos
 *  net.minecraft.world.level.ItemLike
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.LightLayer
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.BlockStateProperties
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraft.world.phys.AABB
 *  net.minecraft.world.phys.BlockHitResult
 *  net.minecraft.world.phys.HitResult
 *  net.minecraft.world.phys.HitResult$Type
 *  net.minecraft.world.phys.Vec3
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.server.ServerLifecycleHooks
 *  org.jetbrains.annotations.NotNull
 */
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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ItemLike;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.NotNull;

public class MinecraftUtils {
    public static void updateBlockState(@Nullable Level world, BlockPos pos, BlockState newState) {
        Optional.ofNullable(world).ifPresent(w -> w.m_7731_(pos, newState, 3));
    }

    @OnlyIn(value=Dist.CLIENT)
    @Nullable
    public static Direction lookingAtFaceDirection() {
        return Optional.ofNullable(Minecraft.m_91087_().f_91074_).map(player -> player.m_19907_(5.0, Minecraft.m_91087_().getPartialTick(), false)).filter(hitResult -> hitResult.m_6662_() == HitResult.Type.BLOCK).map(hitResult -> (BlockHitResult)hitResult).map(BlockHitResult::m_82434_).orElse(null);
    }

    public static <T extends Comparable<T>> Optional<T> getValueOptional(BlockState state, Property<T> property) {
        if (state.m_61138_(property)) {
            return Optional.of(state.m_61143_(property));
        }
        return Optional.empty();
    }

    @OnlyIn(value=Dist.CLIENT)
    public static int getPerceivedLightLevel(BlockPos pos) {
        Minecraft mc = Minecraft.m_91087_();
        ClientLevel level = mc.f_91073_;
        if (level == null) {
            return 0;
        }
        if (level.m_45527_(pos)) {
            return level.m_45517_(LightLayer.SKY, pos);
        }
        return level.m_45524_(pos, 0);
    }

    @OnlyIn(value=Dist.CLIENT)
    public static void sendClientMessage(String mst) {
        LocalPlayer p = Minecraft.m_91087_().f_91074_;
        if (p == null) {
            return;
        }
        p.m_213846_((Component)Component.m_237113_((String)mst));
    }

    @OnlyIn(value=Dist.CLIENT)
    @Nullable
    public static BlockEntity lookingAt() {
        Minecraft mc = Minecraft.m_91087_();
        return Optional.ofNullable(mc.f_91074_).map(player -> player.m_19907_(5.0, mc.getPartialTick(), false)).filter(BlockHitResult.class::isInstance).map(BlockHitResult.class::cast).map(BlockHitResult::m_82425_).flatMap(p -> Optional.ofNullable(mc.f_91073_).map(level -> level.m_7702_(p))).orElse(null);
    }

    @OnlyIn(value=Dist.CLIENT)
    @Nullable
    public static BlockPos lookingAtPos() {
        Minecraft mc = Minecraft.m_91087_();
        return Optional.ofNullable(mc.f_91077_).filter(BlockHitResult.class::isInstance).map(BlockHitResult.class::cast).map(BlockHitResult::m_82425_).orElse(null);
    }

    @OnlyIn(value=Dist.CLIENT)
    @Nullable
    public static Vec3 lookingAtVec() {
        Minecraft mc = Minecraft.m_91087_();
        return Optional.ofNullable(mc.f_91077_).filter(BlockHitResult.class::isInstance).map(BlockHitResult.class::cast).map(HitResult::m_82450_).orElse(null);
    }

    @OnlyIn(value=Dist.CLIENT)
    public static <T extends Descriptive<?>> int maxLength(List<T> descriptive) {
        AtomicInteger maxLen = new AtomicInteger(0);
        descriptive.forEach(c -> {
            int len = Minecraft.m_91087_().f_91062_.m_92852_((FormattedText)c.asComponent().m_6881_().m_130938_(Converter::optionStyle));
            if (len > maxLen.get()) {
                maxLen.set(len);
            }
        });
        return maxLen.get();
    }

    @OnlyIn(value=Dist.CLIENT)
    public static <T extends Descriptive<?>> int maxLength(T ... descriptive) {
        return MinecraftUtils.maxLength(Arrays.asList(descriptive));
    }

    @OnlyIn(value=Dist.CLIENT)
    public static <T extends Descriptive<?>> int maxLength(UnaryOperator<Style> style, List<T> descriptive) {
        AtomicInteger maxLen = new AtomicInteger(0);
        descriptive.forEach(c -> {
            int len = Minecraft.m_91087_().f_91062_.m_92852_((FormattedText)c.asComponent().m_6881_().m_130938_(style));
            if (len > maxLen.get()) {
                maxLen.set(len);
            }
        });
        return maxLen.get();
    }

    public static boolean _isChunkInRange(int x1, int z1, int x2, int z2, int viewDistance) {
        return new ChunkPos(x1, z1).m_45594_(new ChunkPos(x2, z2)) <= viewDistance + 1;
    }

    @OnlyIn(value=Dist.CLIENT)
    public static <T extends Descriptive<?>> int maxLength(UnaryOperator<Style> style, T ... descriptive) {
        return MinecraftUtils.maxLength(style, Arrays.asList(descriptive));
    }

    @OnlyIn(value=Dist.CLIENT)
    public static int maxTitleLength(List<String> descriptive) {
        AtomicInteger maxLen = new AtomicInteger(0);
        descriptive.forEach(c -> {
            int len = Minecraft.m_91087_().f_91062_.m_92852_((FormattedText)Component.m_237113_((String)c).m_130938_(Converter::titleStyle));
            if (len > maxLen.get()) {
                maxLen.set(len);
            }
        });
        return maxLen.get();
    }

    @OnlyIn(value=Dist.CLIENT)
    public static <T> Optional<T> getBlockEntityAt(@NotNull BlockPos pos, Class<T> clazz) {
        return Optional.ofNullable(Minecraft.m_91087_().f_91073_).map(world -> world.getExistingBlockEntity(pos)).filter(clazz::isInstance).map(clazz::cast);
    }

    public static Direction getVerticalDirectionSimple(Direction facing) {
        if (facing.m_122434_() != Direction.Axis.Y) {
            return Direction.UP;
        }
        return Direction.NORTH;
    }

    public static Vec3 toVec3(Vec3i vec3i) {
        return new Vec3((double)vec3i.m_123341_(), (double)vec3i.m_123342_(), (double)vec3i.m_123343_());
    }

    public static Direction getVerticalDirection(BlockState state) {
        if (!state.m_61138_((Property)BlockStateProperties.f_61372_) || !state.m_61138_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE)) {
            return Direction.UP;
        }
        Direction facing = (Direction)state.m_61143_((Property)BlockStateProperties.f_61372_);
        Boolean align = (Boolean)state.m_61143_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
        if (facing.m_122434_() != Direction.Axis.X) {
            if (align.booleanValue()) {
                return Direction.EAST;
            }
            return facing.m_122434_() == Direction.Axis.Y ? Direction.SOUTH : Direction.UP;
        }
        if (align.booleanValue()) {
            return Direction.UP;
        }
        return Direction.SOUTH;
    }

    public static List<Entity> getLivingEntities(Vec3 center, double radius, @NotNull Level level) {
        return level.m_6249_((Entity)null, new AABB(center.f_82479_ - radius, center.f_82480_ - radius, center.f_82481_ - radius, center.f_82479_ + radius, center.f_82480_ + radius, center.f_82481_ + radius), LivingEntity.class::isInstance);
    }

    public static List<Entity> getMobs(Vec3 center, double radius, @NotNull Level level) {
        return level.m_6249_((Entity)null, new AABB(center.f_82479_ - radius, center.f_82480_ - radius, center.f_82481_ - radius, center.f_82479_ + radius, center.f_82480_ + radius, center.f_82481_ + radius), entity -> entity instanceof Monster || entity instanceof FlyingMob);
    }

    public static void broadcastMessage(Component message) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        server.m_6846_().m_11314_().forEach(p -> p.m_213846_(message));
    }

    public static void broadcastMessage(Component message, Vec3 position, double radius) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        server.m_6846_().m_11314_().stream().filter(p -> p.m_20182_().m_82554_(position) < radius).forEach(p -> p.m_213846_(message));
    }

    public static void spawnParticleAt(Vec3 position, ParticleOptions opt) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        server.m_129785_().forEach(lvl -> lvl.m_8767_(opt, position.f_82479_, position.f_82480_, position.f_82481_, 1, 0.0, 0.0, 0.0, 0.0));
    }

    public static void playSoundAt(Vec3 position, SoundEvent soundEvent, float volume, float pitch) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        server.m_129785_().forEach(lvl -> lvl.m_6263_(null, position.f_82479_, position.f_82480_, position.f_82481_, soundEvent, SoundSource.PLAYERS, volume, pitch));
    }

    public static void broadcastMessageAsBook(List<Component> lines) {
        ItemStack book = new ItemStack((ItemLike)Items.f_42615_);
        CompoundTag tag = new CompoundTag();
        tag.m_128359_("title", "\u81ea\u5b9a\u4e49\u4e66\u7c4d");
        tag.m_128359_("author", "\u4f60\u7684\u540d\u5b57");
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
            pages.add((Object)StringTag.m_129297_((String)pageJson));
        }
        tag.m_128365_("pages", (Tag)pages);
        tag.m_128379_("resolved", true);
        book.m_41751_(tag);
    }

    public static void giveItemToAll(ItemStack stack) {
        MinecraftUtils.getAllPlayers().forEach(p -> p.m_36176_(stack.m_41777_(), false));
    }

    public static List<ServerPlayer> getAllPlayers() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return List.of();
        }
        return server.m_6846_().m_11314_();
    }

    public static void broadcastMessage(String message) {
        MinecraftUtils.broadcastMessage((Component)Component.m_237113_((String)message));
    }

    public static void broadcastMessage(String message, Vec3 position, double radius) {
        MinecraftUtils.broadcastMessage((Component)Component.m_237113_((String)message), position, radius);
    }
}

