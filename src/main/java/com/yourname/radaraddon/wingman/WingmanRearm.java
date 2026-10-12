package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.bread.cannon.MountReload;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 着舰后从站旁箱子给胶簇挂架补弹。顶层类；箱子只读已有 BE。
 */
public final class WingmanRearm {

	public static final int CHEST_RANGE = 8;
	private static final int MAX_ROUNDS = 64;

	private WingmanRearm() {}

	public static boolean run(@Nullable ServerLevel sl, @Nullable ServerPlayer player, @Nullable BlockPos station) {
		if (sl == null || station == null) return false;
		List<BlockPos> racks = WingmanDeckScan.clusterBlocks(sl, station);
		if (racks.isEmpty()) {
			if (player != null) player.displayClientMessage(Component.literal("§e甲板上没有胶粘机体"), true);
			return false;
		}
		Set<BlockPos> rackSet = new HashSet<>(racks);
		List<IItemHandler> sources = new ArrayList<>();
		ExistingBlockEntities.forEach(sl, station, CHEST_RANGE, CHEST_RANGE, CHEST_RANGE, be -> {
			if (be == null || rackSet.contains(be.getBlockPos())) return;
			if (!isAmmoSource(be)) return;
			be.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(sources::add);
		});
		if (sources.isEmpty()) {
			if (player != null) player.displayClientMessage(Component.literal("§e站旁 8 格没有箱子/弹药库"), true);
			return false;
		}
		int n = 0;
		outer:
		for (IItemHandler handler : sources) {
			if (handler == null) continue;
			for (int slot = 0; slot < handler.getSlots(); slot++) {
				ItemStack peek = handler.extractItem(slot, 1, true);
				if (peek.isEmpty()) continue;
				ItemStack sim = tryRacks(sl, racks, peek, true);
				if (sim.getCount() >= peek.getCount()) continue;
				ItemStack took = handler.extractItem(slot, 1, false);
				if (took.isEmpty()) continue;
				ItemStack left = tryRacks(sl, racks, took, false);
				if (!left.isEmpty()) {
					ItemStack back = handler.insertItem(slot, left, false);
					if (!back.isEmpty()) {
						net.minecraft.world.Containers.dropItemStack(sl, station.getX() + 0.5, station.getY() + 1,
								station.getZ() + 0.5, back);
					}
				}
				if (left.getCount() < took.getCount()) {
					n++;
					if (n >= MAX_ROUNDS) break outer;
				}
			}
		}
		if (player != null) {
			if (n > 0) {
				player.displayClientMessage(Component.literal("§a补弹 " + n + " 发"), true);
			} else {
				player.displayClientMessage(Component.literal("§e挂架已满或箱子没有对应弹药"), true);
			}
		}
		return n > 0;
	}

	private static boolean isAmmoSource(BlockEntity be) {
		return be instanceof ChestBlockEntity
				|| be instanceof BarrelBlockEntity
				|| be instanceof HopperBlockEntity
				|| be instanceof ShulkerBoxBlockEntity
				|| be instanceof MagazineBlockEntity;
	}

	private static ItemStack tryRacks(ServerLevel sl, List<BlockPos> racks, ItemStack stack, boolean simulate) {
		ItemStack cur = stack;
		for (BlockPos p : racks) {
			if (cur.isEmpty()) return ItemStack.EMPTY;
			ItemStack left = MountReload.insertWorldBlock(sl, p, cur, simulate);
			if (left == null) continue;
			if (left.getCount() < cur.getCount()) cur = left;
		}
		return cur;
	}
}
