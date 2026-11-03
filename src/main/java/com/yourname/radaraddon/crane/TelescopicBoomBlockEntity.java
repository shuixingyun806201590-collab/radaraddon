package com.yourname.radaraddon.crane;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Settings of a telescopic boom (PL-011), on every section; the tip's are the boom's. Same keys and meaning as the
 * turret's nested servo (TelTarget / TelSlew / TelMin / TelMax, here in blocks), so the host's block table carries them
 * through assembly, OrdinanceTelNestOps.stashServo and disassembly exactly like a nested TEL. No ticking.
 */
public class TelescopicBoomBlockEntity extends BlockEntity {

	public static final String NBT_REDSTONE = "TelBoomRedstone";

	private CompoundTag servo = new CompoundTag();
	private boolean redstone = true;

	public TelescopicBoomBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public boolean redstone() {
		return redstone;
	}

	public void setRedstone(boolean on) {
		redstone = on;
		setChanged();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		for (String k : new String[] {"TelTarget", "TelSlew", "TelMin", "TelMax"}) {
			if (servo.contains(k)) {
				tag.putFloat(k, servo.getFloat(k));
			}
		}
		tag.putBoolean(NBT_REDSTONE, redstone);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		servo = new CompoundTag();
		for (String k : new String[] {"TelTarget", "TelSlew", "TelMin", "TelMax"}) {
			if (tag.contains(k)) {
				servo.putFloat(k, tag.getFloat(k));
			}
		}
		redstone = !tag.contains(NBT_REDSTONE) || tag.getBoolean(NBT_REDSTONE);
	}
}
