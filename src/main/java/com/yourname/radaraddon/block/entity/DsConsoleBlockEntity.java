package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.deadlystrike.DsConsoleOps;
import com.yourname.radaraddon.deadlystrike.DsEngagePolicy;
import com.yourname.radaraddon.deadlystrike.DsGraphProgram;
import com.yourname.radaraddon.deadlystrike.DsHooks;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 指挥台存策略和程序图。持久化在这块方块上，内存登记走 {@link DsHooks}。
 */
public class DsConsoleBlockEntity extends BlockEntity implements com.yourname.radaraddon.deadlystrike.DsConsoleHost {

	private DsEngagePolicy policy = DsEngagePolicy.fromDifficulty(2);
	private boolean customProgram;
	private DsGraphProgram program;

	public DsConsoleBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.DS_CONSOLE_BE.get(), pos, state);
	}

	public DsEngagePolicy policy() {
		return policy;
	}

	public boolean customProgram() {
		return customProgram;
	}

	public DsGraphProgram program() {
		return program;
	}

	@Override
	public DsGraphProgram defaultProgram() {
		return com.yourname.radaraddon.deadlystrike.DsLibraryOps.worldDefault(getLevel(), false, false);
	}

	@Override
	public boolean airConsole() {
		return false;
	}

	public void applyLocal(DsEngagePolicy next, boolean custom, DsGraphProgram graph) {
		policy = next == null ? DsEngagePolicy.fromDifficulty(2) : next;
		customProgram = custom && graph != null && !graph.isEmpty();
		program = customProgram ? new DsGraphProgram(graph.copyNodes()) : null;
		setChanged();
		DsConsoleOps.push(this);
	}

	public void detach() {
		Level level = getLevel();
		long ship = DsConsoleOps.shipOf(level, getBlockPos());
		if (ship > 0L) {
			DsHooks.clear(ship);
		}
	}

	public static void tick(Level level, BlockPos pos, BlockState state, DsConsoleBlockEntity be) {
		if (level == null || level.isClientSide || be == null) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if ((level.getGameTime() % 40L) != 0L) {
			return;
		}
		DsConsoleOps.push(be);
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.put("pol", policy.save());
		tag.putBoolean("custom", customProgram);
		if (customProgram && program != null) {
			tag.put("prog", program.save());
		}
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		policy = DsEngagePolicy.load(tag.getCompound("pol"));
		customProgram = tag.getBoolean("custom");
		program = customProgram ? DsGraphProgram.load(tag.getCompound("prog")) : null;
		if (program != null && program.isEmpty()) {
			customProgram = false;
			program = null;
		}
	}
}
