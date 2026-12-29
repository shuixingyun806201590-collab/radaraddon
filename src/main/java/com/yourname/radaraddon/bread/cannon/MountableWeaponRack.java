package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.block.Lmur305RackBlock;
import com.yourname.radaraddon.bread.block.Mixedjdamrack1Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack2Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack3Block;
import com.yourname.radaraddon.bread.block.Mixedglidebomb1Block;
import com.yourname.radaraddon.bread.block.Mixedglidebomb2Block;
import com.yourname.radaraddon.bread.block.Mixedglidebomb3Block;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack1Block;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack2Block;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack3Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile1Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile2Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile3Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile4Block;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Marker helper: radaraddon pylons that can sit on CBC {@code cannon_mount}
 * or ride a Create / TAOV {@code cannon_companion} contraption.
 */
public final class MountableWeaponRack {

	private MountableWeaponRack() {}

	public static boolean isFamily(@Nullable BlockState state) {
		if (state == null || state.isAir()) {
			return false;
		}
		LaserPodRackScan.Slot slot = LaserPodRackScan.classify(state, BlockPos.ZERO);
		return slot != null && slot.kind() != 21;
	}

	public static boolean isFamily(@Nullable Block block) {
		return block != null && isFamily(block.defaultBlockState());
	}

	public static Direction facing(BlockState state) {
		if (state != null && state.hasProperty(HorizontalDirectionalBlock.FACING)) {
			return state.getValue(HorizontalDirectionalBlock.FACING);
		}
		return Direction.NORTH;
	}

	public static BlockState copyFacing(BlockState from, BlockState to) {
		if (from == null || to == null) {
			return to;
		}
		for (Map.Entry<Property<?>, Comparable<?>> entry : from.getValues().entrySet()) {
			Property<?> prop = to.getBlock().getStateDefinition().getProperty(entry.getKey().getName());
			if (prop == null) {
				continue;
			}
			try {
				@SuppressWarnings({"unchecked", "rawtypes"})
				BlockState next = to.setValue((Property) prop, (Comparable) entry.getValue());
				to = next;
			} catch (Exception ignored) {
			}
		}
		return to;
	}

	/** After a successful shot: decrement mixed racks, otherwise empty pylon. */
	public static BlockState nextAfterFire(BlockState current) {
		if (current == null || current.isAir()) {
			return MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState();
		}
		BlockState kg = com.yourname.radaraddon.munitions.kg.KgDrop.nextAfterFire(current);
		if (kg != null) return kg;
		Block b = current.getBlock();
        if (b instanceof Lmur305RackBlock && current.hasProperty(Lmur305RackBlock.COUNT)) {
            int count = Lmur305RackBlock.rounds(current);
            return count > 1 ? current.setValue(Lmur305RackBlock.COUNT, count - 1)
                    : copyFacing(current, MianbaosModernwarfareModBlocks.MIXEDRACK.get().defaultBlockState());
        }
		if (RocketpodOps.isLight(b)) {
			return RocketpodOps.nextLight(current);
		}
		if (RocketpodOps.isMedium(b)) {
			return current;
		}
		BlockState next;
		if (b instanceof Mixedracklasermissile4Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_4.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_3.get().defaultBlockState();
		} else if (b instanceof Mixedracklasermissile3Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_3.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_2.get().defaultBlockState();
		} else if (b instanceof Mixedracklasermissile2Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_2.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_1.get().defaultBlockState();
		} else if (b instanceof Mixedracklasermissile1Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_1.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDRACK.get().defaultBlockState();
		} else if (b instanceof Mixedjdamrack3Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_3.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_2.get().defaultBlockState();
		} else if (b instanceof Mixedjdamrack2Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_2.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_1.get().defaultBlockState();
		} else if (b instanceof Mixedjdamrack1Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_1.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDBOMBRACK.get().defaultBlockState();
		} else if (b instanceof Mixedglidebomb3Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_3.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_2.get().defaultBlockState();
		} else if (b instanceof Mixedglidebomb2Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_2.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_1.get().defaultBlockState();
		} else if (b instanceof Mixedglidebomb1Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_1.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDBOMBRACK.get().defaultBlockState();
		} else if (b instanceof Mixedmediumbombrack3Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_3.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_2.get().defaultBlockState();
		} else if (b instanceof Mixedmediumbombrack2Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_2.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_1.get().defaultBlockState();
		} else if (b instanceof Mixedmediumbombrack1Block
				|| b == MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_1.get()) {
			next = MianbaosModernwarfareModBlocks.MIXEDBOMBRACK.get().defaultBlockState();
		} else {
			next = MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState();
		}
		return copyFacing(current, next);
	}
}
