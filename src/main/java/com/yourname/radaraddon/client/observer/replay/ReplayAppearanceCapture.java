package com.yourname.radaraddon.client.observer.replay;

import com.yourname.radaraddon.observer.ReplayMaterialCapture;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Map;

/** Client compatibility entry; server and client use the same material-only whitelist. */
public final class ReplayAppearanceCapture {
    private ReplayAppearanceCapture() {}
    public static boolean isCopycat(BlockState state) { return ReplayMaterialCapture.isCopycat(state); }
    public static Map<String, String> capture(BlockState state, BlockEntity existing) { return ReplayMaterialCapture.capture(state, existing); }
    public static long retainedBytes(Map<String, String> materials) { return ReplayMaterialCapture.retainedBytes(materials); }
}
