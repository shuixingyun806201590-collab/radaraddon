package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.DsAiAsset;
import com.yourname.radaraddon.deadlystrike.v2.DsAssetCodec;
import com.yourname.radaraddon.deadlystrike.v2.DsBrainRuntime;
import com.yourname.radaraddon.deadlystrike.v2.DsCompileResult;
import com.yourname.radaraddon.deadlystrike.v2.DsModuleCompiler;
import com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Binds a saved V2 brain when the ship loads. A broken text holds the ship off V1. */
public final class DsBrainV2Attach {

	private static final java.util.Map<Long, String> OWNERS = new java.util.HashMap<>();

	private DsBrainV2Attach() {
	}

	public static void ensure(Level level, BlockPos pos, String text, String savedState) {
		if (text == null || text.isBlank() || level == null || pos == null) {
			return;
		}
		long ship = DsConsoleOps.shipOf(level, pos);
		if (ship <= 0L) return;
        String owner = key(level, pos);
        String present = OWNERS.putIfAbsent(ship, owner);
        if ((present != null && !present.equals(owner))
                || (DsV2Bindings.engaged(ship) && !DsV2Bindings.auto(ship))) {
			return;
		}
		DsAiAsset asset = DsAssetCodec.decode(text);
		DsCompileResult compiled = asset == null ? null : DsModuleCompiler.compile(asset.brain);
		if (compiled == null || !compiled.ok()) {
			DsV2Bindings.holdBroken(ship);
			return;
		}
		DsBrainRuntime runtime = new DsBrainRuntime(compiled.brain);
        try { runtime.restoreState(savedState); }
        catch (IllegalArgumentException ex) { DsV2Bindings.holdBroken(ship); return; }
        DsV2Bindings.bind(ship, runtime);
		DsV2Bindings.remember(ship, asset);
	}

    public static boolean release(Level level, BlockPos pos, long ship) {
        String owner = OWNERS.get(ship);
        if (owner != null && !owner.equals(key(level, pos))) return false;
        OWNERS.remove(ship);
        return true;
    }
    public static boolean canApply(Level level, BlockPos pos, long ship) {
        String owner = OWNERS.get(ship);
        return owner == null || owner.equals(key(level, pos));
    }
    public static String state(Level level, BlockPos pos, String fallback) {
        if (level == null || level.isClientSide) return fallback;
        long ship = DsConsoleOps.shipOf(level, pos);
        DsBrainRuntime runtime = DsV2Bindings.get(ship);
        return runtime != null && key(level, pos).equals(OWNERS.get(ship)) ? runtime.saveState() : fallback;
    }
    public static void clear() { OWNERS.clear(); }
    private static String key(Level level, BlockPos pos) {
        return level.dimension().location() + ":" + pos.asLong();
    }
}
