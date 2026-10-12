package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.SensorDisplayBlock;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.display.SensorDisplayLayout;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Maps a {@link BlockHitResult} on a SensorDisplay multiblock to PPI UV in [0,1]×[0,1].
 */
public final class SensorDisplayHitUtil {

    private static final float BORDER = 0.5f / 16.0f;
    private static final float MARGIN = 0.25f / 16.0f;

    private SensorDisplayHitUtil() {}

    @Nullable
    public static float[] hitToPpiUv(BlockHitResult hit, SensorDisplayBlockEntity clicked) {
        SensorDisplayBlockEntity master = clicked.resolveMaster();
        if (master == null) master = clicked;

        BlockState state = clicked.getBlockState();
        if (!(state.getBlock() instanceof SensorDisplayBlock)) return null;
        Direction facing = SensorDisplayLayout.facingOf(state);
        boolean hud = SensorDisplayBlock.isHudGlass(state);
        boolean backFace = hud && hit.getDirection() == facing.getOpposite();
        if (hit.getDirection() != facing && !backFace) return null;

        SensorDisplayLayout.Axes ax = SensorDisplayLayout.axes(state);
        BlockPos bp = hit.getBlockPos();
        Vec3 loc = hit.getLocation();
        double lx = loc.x - bp.getX();
        double ly = loc.y - bp.getY();
        double lz = loc.z - bp.getZ();

        float fu = SensorDisplayLayout.localAlong(ax.right(), lx, ly, lz);
        float fv = SensorDisplayLayout.localAlong(ax.up(), lx, ly, lz);
        fu = clamp01(fu);
        fv = clamp01(fv);

        double asmU = clicked.getOffsetU() + fu;
        double asmV = clicked.getOffsetV() + fv;

        float inset = BORDER + MARGIN;
        float asmW = Math.max(1, master.getWidth());
        float asmH = Math.max(1, master.getHeight());
        float contentW = asmW - 2.0f * inset;
        float contentH = asmH - 2.0f * inset;
        if (contentW <= 0.01f || contentH <= 0.01f) return null;

        float side = Math.min(contentW, contentH);
        float ox = (contentW - side) * 0.5f;
        float oy = (contentH - side) * 0.5f;

        double cu = asmU - inset;
        double cv = asmV - inset;
        if (cu < ox || cu > ox + side || cv < oy || cv > oy + side) return null;

        float u = (float) ((cu - ox) / side);
        float v = (float) (1.0 - (cv - oy) / side);
        if (backFace) u = 1.0f - u;
        return new float[]{u, v};
    }

    @Nullable
    public static SensorDisplayBlockEntity resolveMasterLooking(Minecraft mc) {
        if (mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.BLOCK) return null;
        if (mc.level == null) return null;
        BlockHitResult bhr = (BlockHitResult) mc.hitResult;
        BlockEntity be = ExistingBlockEntities.get(mc.level, bhr.getBlockPos());
        if (!(be instanceof SensorDisplayBlockEntity display)) return null;
        SensorDisplayBlockEntity master = display.resolveMaster();
        return master != null ? master : display;
    }

    @Nullable
    public static float[] lookingUv(Minecraft mc) {
        if (mc == null || mc.level == null || !(mc.hitResult instanceof BlockHitResult bhr)) return null;
        BlockEntity be = ExistingBlockEntities.get(mc.level, bhr.getBlockPos());
        if (!(be instanceof SensorDisplayBlockEntity clicked)) return null;
        return hitToPpiUv(bhr, clicked);
    }

    private static float clamp01(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }
}
