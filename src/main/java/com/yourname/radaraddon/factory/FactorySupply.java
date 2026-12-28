package com.yourname.radaraddon.factory;

import com.yourname.radaraddon.company.tech.TechCatalog;
import com.yourname.radaraddon.factory.FactoryBindings.Address;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Server-thread boundary. The address passed to deliver comes from a saved order, never from a packet. */
public final class FactorySupply {
    private FactorySupply() {}

    static boolean isMaterial(ItemStack stack) {
        if (stack.is(Items.IRON_INGOT) || stack.is(Items.COPPER_INGOT) || stack.is(Items.REDSTONE)
                || stack.is(Items.COAL) || stack.is(Items.GUNPOWDER) || stack.is(FactoryBlocks.MATERIALS_ITEM.get())
                || stack.is(FactoryBlocks.FUEL_ITEM.get())) return true;
        return stack.is(Items.STONE_BRICKS) || "create:andesite_alloy".equals(String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem())));
    }

    private static boolean allowed(ServerPlayer player) {
        return player != null && !(player instanceof FakePlayer) && !player.isSpectator() && player.isAlive()
                && player.serverLevel().getServer().isSameThread();
    }

    private static DispatchTerminalEntity owned(ServerLevel level, BlockPos pos, UUID owner) {
        if (level == null || pos == null || owner == null) return null;
        if (ExistingBlockEntities.get(level, pos) instanceof DispatchTerminalEntity port
                && owner.equals(port.owner()) && port.present() && port.getBlockState().is(FactoryBlocks.TERMINAL.get())) return port;
        return null;
    }

    private static DispatchTerminalEntity nearby(ServerPlayer player, BlockPos pos) {
        if (!allowed(player)) return null;
        DispatchTerminalEntity port = owned(player.serverLevel(), pos, player.getUUID());
        return port != null && NetworkGuards.requireNearBlock(player, pos, 8)
                && player.serverLevel().mayInteract(player, pos) ? port : null;
    }

    static boolean canAccess(ServerPlayer player, BlockPos pos) { return nearby(player, pos) != null; }

    /** Server automation uses the same output-only extraction view as a hopper, never the ingredient store. */
    public static IItemHandler adjacentPort(ServerPlayer owner, BlockPos box, Direction side) {
        if (!allowed(owner) || box == null || side == null) return null;
        ServerLevel level = owner.serverLevel();
        BlockPos at = box.relative(side);
        DispatchTerminalEntity port = owned(level, at, owner.getUUID());
        if (port == null || !level.mayInteract(owner, box) || !level.mayInteract(owner, at)) return null;
        return port.getCapability(ForgeCapabilities.ITEM_HANDLER, side.getOpposite()).orElse(null);
    }

    private static DispatchTerminalEntity resolve(ServerLevel level, UUID owner, Address address) {
        if (level == null || address == null || !level.dimension().location().equals(address.dim())) return null;
        DispatchTerminalEntity port = owned(level, address.pos(), owner);
        return port != null && address.matches(level, port) ? port : null;
    }

    private static Address selected(ServerPlayer player) {
        return FactoryBindings.get(player.serverLevel().getServer()).lookup(player.getUUID());
    }

    static void select(ServerLevel level, DispatchTerminalEntity port) {
        if (port.owner() != null && port.present()) FactoryBindings.get(level.getServer()).select(level, port);
    }

    static void forget(ServerLevel level, DispatchTerminalEntity port) {
        if (port.owner() != null) FactoryBindings.get(level.getServer()).forget(level, port);
    }

    public static CompoundTag binding(ServerPlayer player) {
        if (!allowed(player)) return new CompoundTag();
        Address address = selected(player);
        if (address == null || !address.dim().equals(player.serverLevel().dimension().location())) return new CompoundTag();
        return address.tag(resolve(player.serverLevel(), player.getUUID(), address) != null);
    }

    public static CompoundTag terminal(ServerPlayer player, BlockPos pos) {
        DispatchTerminalEntity port = nearby(player, pos);
        if (port == null) return new CompoundTag();
        CompoundTag tag = Address.of(player.serverLevel(), port).tag(true);
        Address address = selected(player);
        tag.putBoolean("selected", address != null && address.matches(player.serverLevel(), port));
        port.preview(tag);
        return tag;
    }

    public static boolean configure(ServerPlayer player, BlockPos pos, String name, boolean makeDefault) {
        DispatchTerminalEntity port = nearby(player, pos);
        if (port == null) return false;
        port.rename(name);
        Address address = selected(player);
        if (makeDefault || (address != null && address.matches(player.serverLevel(), port))) select(player.serverLevel(), port);
        return true;
    }

    private static DispatchTerminalEntity source(ServerPlayer player) {
        DispatchTerminalEntity port = resolve(player.serverLevel(), player.getUUID(), selected(player));
        return port != null && player.serverLevel().mayInteract(player, port.getBlockPos()) ? port : null;
    }

    public static Map<String, Integer> available(ServerPlayer player, Collection<String> itemIds) {
        if (!allowed(player) || itemIds == null || itemIds.isEmpty()) return Map.of();
        return FactoryInventory.available(player, source(player), itemIds);
    }

    public static boolean take(ServerPlayer player, TechCatalog.Recipe recipe, int qty) {
        if (!allowed(player) || recipe == null || qty < 1 || qty > 16 || recipe.inputs().isEmpty()) return false;
        return FactoryInventory.take(player, source(player), recipe.inputs(), qty);
    }

    /** Return the count still owed, including when the original port has gone away or unloaded. */
    public static int deliver(MinecraftServer server, UUID owner, CompoundTag binding, ItemStack goods) {
        if (goods == null || goods.isEmpty()) return 0;
        if (server == null || !server.isSameThread() || owner == null) return goods.getCount();
        Address address = Address.read(binding);
        if (address == null) return goods.getCount();
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, address.dim()));
        DispatchTerminalEntity port = resolve(level, owner, address);
        return port == null ? goods.getCount() : port.receive(goods);
    }
}
