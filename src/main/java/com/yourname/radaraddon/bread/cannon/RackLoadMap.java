package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.block.Lmur305RackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * Empty / mixed pylon + munition item → next loaded {@link BlockState}.
 * Mirrors the hand-reload procedures so Create arms / TAOV reload can share one path.
 */
public final class RackLoadMap {

	private RackLoadMap() {}

	@Nullable
	public static BlockState nextLoaded(BlockState current, ItemStack stack) {
		if (current == null || current.isAir() || stack == null || stack.isEmpty()) {
			return null;
		}
		if (current.getBlock() instanceof com.yourname.radaraddon.bread.block.CombinedRackBlock rack) return rack.insert(current, stack);
        if (stack.is(MianbaosModernwarfareModItems.LMUR_305.get())) {
            if (current.is(MianbaosModernwarfareModBlocks.RACK.get()))
                return MountableWeaponRack.copyFacing(current, MianbaosModernwarfareModBlocks.LMUR_305_RACK.get().defaultBlockState());
            if (current.is(MianbaosModernwarfareModBlocks.MIXEDRACK.get()))
                return MountableWeaponRack.copyFacing(current, MianbaosModernwarfareModBlocks.LMUR_305_QUAD_RACK.get()
                        .defaultBlockState().setValue(Lmur305RackBlock.COUNT, 1));
            if (current.is(MianbaosModernwarfareModBlocks.LMUR_305_QUAD_RACK.get()) && Lmur305RackBlock.rounds(current) < 4)
                return current.setValue(Lmur305RackBlock.COUNT, Lmur305RackBlock.rounds(current) + 1);
            return null;
        }
		if (stack.getItem() instanceof com.yourname.radaraddon.fleet.FleetAmmoItem a) {
            var ordinary=com.yourname.radaraddon.fleet.FleetLauncherKind.ordinaryRack(a.round);
            if(current.is(MianbaosModernwarfareModBlocks.RACK.get())&&ordinary!=null)
                return MountableWeaponRack.copyFacing(current,com.yourname.radaraddon.fleet.FleetRegistry.LAUNCHERS.get(ordinary).get().defaultBlockState()).setValue(com.yourname.radaraddon.fleet.FleetLauncherBlock.AMMO,1);
            if (current.getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock f && f.kind.round == a.round) {
                int count=current.getValue(com.yourname.radaraddon.fleet.FleetLauncherBlock.AMMO);
                return count<f.kind.cells?current.setValue(com.yourname.radaraddon.fleet.FleetLauncherBlock.AMMO,count+1):null;
            }
        }
        if (current.is(MianbaosModernwarfareModBlocks.RACK.get())) {
            BlockState singleRail = AirRoundMount.loaded(current, stack);
            if (singleRail != null) return singleRail;
        }
        if (current.is(MianbaosModernwarfareModBlocks.RACK.get()) && stack.is(MianbaosModernwarfareModItems.HEAVY_NUCLEAR_CRUISE.get())) {
            BlockState loaded = MianbaosModernwarfareModBlocks.NUCLEARCRUISEMISSILERACK.get().defaultBlockState();
            return MountableWeaponRack.copyFacing(current, loaded)
                    .setValue(com.yourname.radaraddon.bread.block.NuclearcruisemissilerackBlock.HEAVY, true);
        }
        if (current.is(MianbaosModernwarfareModBlocks.RACK.get()) && stack.is(MianbaosModernwarfareModItems.KH101.get())) {
            BlockState loaded = MianbaosModernwarfareModBlocks.CRUISEMISSILERACK.get().defaultBlockState();
            return MountableWeaponRack.copyFacing(current, loaded)
                    .setValue(com.yourname.radaraddon.bread.block.CruisemissilerackBlock.KH101, true);
        }
        BlockState kg = com.yourname.radaraddon.munitions.kg.KgDrop.nextLoaded(current, stack);
        if (kg != null) return kg;
        BlockState rocket = RocketpodOps.nextLoaded(current, stack);
		if (rocket != null) {
			return rocket;
		}
		Item item = stack.getItem();
		Block cur = current.getBlock();
		Block next = nextBlock(cur, item);
		if (next == null) {
			return null;
		}
		return MountableWeaponRack.copyFacing(current, next.defaultBlockState());
	}

	/**
	 * 空手/导弹右键空挂架：按物品映射到对应满挂架，不走火箭巢。
	 * 火箭弹仍由 {@link RocketpodOps#reload} 处理。
	 */
	public static boolean tryPlayerReload(LevelAccessor world, BlockPos pos, @Nullable Player player) {
		return tryPlayerReload(world, pos, player, InteractionHand.MAIN_HAND);
	}

	public static boolean tryPlayerReload(LevelAccessor world, BlockPos pos, @Nullable Player player, InteractionHand hand) {
		if (world == null || pos == null || player == null) {
			return false;
		}
        if (!(world instanceof Level live) || !com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(live)) return false;
		ItemStack held = player.getItemInHand(hand);
		if (held.isEmpty() || RocketpodOps.isRocketAmmo(held)) {
			return false;
		}
		BlockState cur = world.getBlockState(pos);
		BlockState next = nextLoaded(cur, held);
		if (next == null || next.equals(cur)) {
			return false;
		}
		if (world instanceof Level client && client.isClientSide()) return true;
        if (next.getBlock() == cur.getBlock()) {
            if (!world.setBlock(pos, next, 3)) return false;
        } else {
            RackStateSwap.setKeepingData(world, pos, next);
            if (!world.getBlockState(pos).equals(next)) return false;
        }
		if (world instanceof Level level) {
			var sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.candle.place"));
			if (sound != null) {
				if (!level.isClientSide()) {
					level.playSound(null, pos, sound, SoundSource.BLOCKS, 1f, 1f);
				} else {
					level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
							sound, SoundSource.BLOCKS, 1f, 1f, false);
				}
			}
			if (!level.isClientSide() && !player.getAbilities().instabuild) {
				held.shrink(1);
			}
			com.yourname.radaraddon.munition.MunitionLoad.onInserted(world, pos);
		}
		return true;
	}

	/**
	 * PERF-2 (spark kZXl54ZppQ: ~1.2% of the server thread, Create arms trying every block they reach): the answer for a
	 * (block, item) pair never changes once the registries are frozen, but every call re-resolved up to ~40
	 * RegistryObjects, each allocating. Memoised per pair, null answers included; the table below is unchanged.
	 */
	private static final java.util.concurrent.ConcurrentHashMap<Item, java.util.concurrent.ConcurrentHashMap<Block, Object>> NEXT =
			new java.util.concurrent.ConcurrentHashMap<>();
	private static final Object NONE = new Object();

	@Nullable
	private static Block nextBlock(Block cur, Item item) {
		if (cur == null || item == null) return nextBlockUncached(cur, item);
		java.util.concurrent.ConcurrentHashMap<Block, Object> byBlock = NEXT.get(item);
		if (byBlock == null) {
			byBlock = new java.util.concurrent.ConcurrentHashMap<>();
			java.util.concurrent.ConcurrentHashMap<Block, Object> raced = NEXT.putIfAbsent(item, byBlock);
			if (raced != null) byBlock = raced;
		}
		Object hit = byBlock.get(cur);
		if (hit == null) {
			Block next = nextBlockUncached(cur, item);
			hit = next == null ? NONE : next;
			byBlock.put(cur, hit);
		}
		return hit == NONE ? null : (Block) hit;
	}

	@Nullable
	static Block nextBlockUncached(Block cur, Item item) {
		// empty universal pylon
		if (cur == MianbaosModernwarfareModBlocks.RACK.get()) {
			if (item == com.yourname.radaraddon.pbk.PbkContent.BOMB) return com.yourname.radaraddon.pbk.PbkContent.RACK;
			if (item == com.yourname.radaraddon.pbk.PbkContent.JSOW) return com.yourname.radaraddon.pbk.PbkContent.JSOW_RACK;
			if (item == MianbaosModernwarfareModItems.LASER_GUIDED_MISSILE.get()) {
				return MianbaosModernwarfareModBlocks.LASER_GUIDED_MISSILE_RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.BOMBITEM.get()) {
				return MianbaosModernwarfareModBlocks.BOMBRACK.get();
			}
			if (item == MianbaosModernwarfareModItems.MEDIUM_MISSILE.get()) {
				return MianbaosModernwarfareModBlocks.MEDIUM_MISSILE_RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.JDAM_1.get()) {
				return MianbaosModernwarfareModBlocks.JDAM_1RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.JDAM_2.get()) {
				return MianbaosModernwarfareModBlocks.JDAM_2RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.GLIDEBOMBITEM.get()) {
				return MianbaosModernwarfareModBlocks.GLIDEBOMBRACK.get();
			}
			if (item == MianbaosModernwarfareModItems.CLUSTERBOMBITEM.get()) {
				return MianbaosModernwarfareModBlocks.CLUSTER_BOMBRACK.get();
			}
			if (item == MianbaosModernwarfareModItems.CLOSEMISSILE_1.get()) {
				return MianbaosModernwarfareModBlocks.CLOSE_MISSILE_1RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.CLOSEMISSILE_2.get()) {
				return MianbaosModernwarfareModBlocks.CLOSE_MISSILE_2RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.CLOSEMISSILE_3.get()) {
				return MianbaosModernwarfareModBlocks.CLOSE_MISSILE_3RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.FAR_MISSILE_1.get()) {
				return MianbaosModernwarfareModBlocks.FAR_MISSILE_1RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.FAR_MISSILE_2.get()) {
				return MianbaosModernwarfareModBlocks.FAR_MISSILE_2RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.ARM_MISSILE.get()) {
				return MianbaosModernwarfareModBlocks.ARM_MISSILE_RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.EARTHPENETRATORBOMBITEM.get()) {
				return MianbaosModernwarfareModBlocks.EARTHPENETRATORBOMBRACK.get();
			}
			if (item == MianbaosModernwarfareModItems.AGMMISSILE_1.get()) {
				return MianbaosModernwarfareModBlocks.AGM_MISSILE_1RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.AGMMISSILE_2.get()) {
				return MianbaosModernwarfareModBlocks.AGM_MISSILE_2RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.AGMMISSILE_3.get()) {
				return MianbaosModernwarfareModBlocks.AGM_MISSILE_3RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.AGMMISSILE_4.get()) {
				return MianbaosModernwarfareModBlocks.AGM_MISSILE_4RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.TVGUIDEDMISSILE.get()) {
				return MianbaosModernwarfareModBlocks.TV_GUIDED_MISSILE_RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.HIGHRESISTANCEBOMB.get()) {
				return MianbaosModernwarfareModBlocks.HIGHRESISTANCEBOMBRACK.get();
			}
			if (item == MianbaosModernwarfareModItems.FIRE_BOMBITEM.get()) {
				return MianbaosModernwarfareModBlocks.FIRE_BOMBRACK.get();
			}
			if (item == MianbaosModernwarfareModItems.GASBOMBITEM.get()) {
				return MianbaosModernwarfareModBlocks.GASBOMBRACK.get();
			}
			if (item == MianbaosModernwarfareModItems.AIRMINE_AP_ITEM.get()) {
				return MianbaosModernwarfareModBlocks.AIRMINE_AP_RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.AIRMINE_AT_ITEM.get()) {
				return MianbaosModernwarfareModBlocks.AIRMINE_AT_RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.AIRMINE_FIRE_ITEM.get()) {
				return MianbaosModernwarfareModBlocks.AIRMINE_FIRE_RACK.get();
			}
			if (item == MianbaosModernwarfareModItems.CRUISEMISSILEITEM.get()) {
				return MianbaosModernwarfareModBlocks.CRUISEMISSILERACK.get();
			}
			if (item == MianbaosModernwarfareModItems.MEDIUM_BOMBITEM.get()) {
				return MianbaosModernwarfareModBlocks.MEDIUM_BOMBRACK.get();
			}
			if (item == MianbaosModernwarfareModItems.NUCLEARBOMBITEM.get()) {
				return MianbaosModernwarfareModBlocks.NUCLEARBOMBRACK.get();
			}
            if (item == MianbaosModernwarfareModItems.NUCLEARCRUISEMISSILEITEM.get()) {
				return MianbaosModernwarfareModBlocks.NUCLEARCRUISEMISSILERACK.get();
			}
			if (item == MianbaosModernwarfareModItems.FARROCKETSEXPLOSION.get()) {
				return MianbaosModernwarfareModBlocks.FARROCKETHERACK.get();
			}
			if (item == MianbaosModernwarfareModItems.FARROCKETSFIRE.get()) {
				return MianbaosModernwarfareModBlocks.FARROCKETFIRERACK.get();
			}
			if (item == MianbaosModernwarfareModItems.FARROCKETSCLUSTER.get()) {
				return MianbaosModernwarfareModBlocks.FARROCKETCLUSTERRACK.get();
			}
			if (item == MianbaosModernwarfareModItems.FARROCKETLASERGUIDED.get()) {
				return MianbaosModernwarfareModBlocks.FARROCKETLASERGUIDEDRACK.get();
			}
			if (item == MianbaosModernwarfareModItems.FARROCKETSWP.get()) {
				return MianbaosModernwarfareModBlocks.FARROCKETWPRACK.get();
			}
			if (item == MianbaosModernwarfareModItems.LITTLEBOMBITEM.get()) {
				return MianbaosModernwarfareModBlocks.LITTILEBOMBRACK.get();
			}
			return null;
		}

		if (item == MianbaosModernwarfareModItems.LASER_GUIDED_MISSILE.get()) {
			if (cur == MianbaosModernwarfareModBlocks.MIXEDRACK.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_1.get();
			}
			if (cur == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_1.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_2.get();
			}
			if (cur == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_2.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_3.get();
			}
			if (cur == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_3.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_4.get();
			}
		}

		if (item == MianbaosModernwarfareModItems.MEDIUM_BOMBITEM.get()) {
			if (cur == MianbaosModernwarfareModBlocks.MIXEDBOMBRACK.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_1.get();
			}
			if (cur == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_1.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_2.get();
			}
			if (cur == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_2.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_3.get();
			}
		}

		if (item == MianbaosModernwarfareModItems.JDAM_1.get()) {
			if (cur == MianbaosModernwarfareModBlocks.MIXEDBOMBRACK.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_1.get();
			}
			if (cur == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_1.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_2.get();
			}
			if (cur == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_2.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_3.get();
			}
		}

		if (item == MianbaosModernwarfareModItems.GLIDEBOMBITEM.get()) {
			if (cur == MianbaosModernwarfareModBlocks.MIXEDBOMBRACK.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_1.get();
			}
			if (cur == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_1.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_2.get();
			}
			if (cur == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_2.get()) {
				return MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_3.get();
			}
		}

		return null;
	}

	public static boolean isAaAmmo(ItemStack stack) {
		return AaLauncherAmmo.isAaAmmo(stack);
	}
}
