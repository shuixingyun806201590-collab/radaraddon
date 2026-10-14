package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.deadlystrike.DsBrainV2Attach;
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
	private String brainV2 = "";
    private net.minecraft.nbt.Tag rawBrainV2;
    private String runtimeV2 = "";
	private String deployMarker = "";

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

	public void applyBrainV2(String text) {
		rawBrainV2 = null;
        brainV2 = text == null ? "" : text;
		setChanged();
	}

	public String brainText() {
		return rawBrainV2 != null && !(rawBrainV2 instanceof net.minecraft.nbt.StringTag) ? "invalid-v2-nbt" : (brainV2 == null ? "" : brainV2);
	}

	public String deployMarker() {
		return deployMarker == null ? "" : deployMarker;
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
        if (!brainText().isBlank()) return;
		policy = next == null ? DsEngagePolicy.fromDifficulty(2) : next;
		customProgram = custom && graph != null && !graph.isEmpty();
		program = customProgram ? new DsGraphProgram(graph.copyNodes()) : null;
		setChanged();
		DsConsoleOps.push(this);
	}

	public void detach() {
		Level level = getLevel();
		long ship = DsConsoleOps.shipOf(level, getBlockPos());
		if (ship > 0L && DsBrainV2Attach.release(getLevel(), getBlockPos(), ship)) {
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
		if (level instanceof net.minecraft.server.level.ServerLevel sl
                && !com.yourname.radaraddon.deadlystrike.DsRtbExchange.hostReady(sl, pos, be.deployMarker())) return;
        DsBrainV2Attach.ensure(level, pos, be.brainText(), be.runtimeV2);
		if ((level.getGameTime() % 40L) != 0L) {
			return;
		}
		DsConsoleOps.push(be);
	}

    @Override
    public void setRemoved() {
        if (level instanceof net.minecraft.server.level.ServerLevel && VS2ReflectionHelper.isLiveMinecraftLevel(level)) detach();
        super.setRemoved();
    }

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
        if (!deployMarker().isBlank()) tag.putString("dsDeploy", deployMarker());
		tag.put("pol", policy.save());
		tag.putBoolean("custom", customProgram);
		if (customProgram && program != null) {
			tag.put("prog", program.save());
		}
		if (rawBrainV2 != null) tag.put("dsBrainV2", rawBrainV2.copy());
        else if (brainV2 != null && !brainV2.isBlank()) tag.putString("dsBrainV2", brainV2);
        if (!brainText().isBlank()) {
            runtimeV2 = DsBrainV2Attach.state(level, worldPosition, runtimeV2);
            tag.putString("dsBrainV2Runtime", runtimeV2);
        }
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		policy = DsEngagePolicy.load(tag.getCompound("pol"));
		customProgram = tag.getBoolean("custom");
		program = customProgram ? DsGraphProgram.load(tag.getCompound("prog")) : null;
		rawBrainV2 = tag.contains("dsBrainV2") ? tag.get("dsBrainV2").copy() : null;
        brainV2 = tag.getString("dsBrainV2");
        runtimeV2 = tag.getString("dsBrainV2Runtime");
		deployMarker = tag.getString("dsDeploy");
		if (program != null && program.isEmpty() && (brainV2 == null || brainV2.isBlank())) {
			customProgram = false;
			program = null;
		}
	}
}
