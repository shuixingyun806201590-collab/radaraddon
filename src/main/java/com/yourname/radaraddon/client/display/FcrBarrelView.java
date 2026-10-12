package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.CannonScopeAimSample;
import com.yourname.radaraddon.ordnance.OrdinanceTelFcr;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * 火控「炮管/光学」视角：哪些武器可显示、镜头位姿如何取。
 * 当前仅防空炮座（kind 21）；日后大口径火炮可扩 {@link #kindEligible}。
 */
public final class FcrBarrelView {

    private FcrBarrelView() {}

    /** 预留接口：导弹炮座 / 未来火炮 */
    public static boolean kindEligible(byte kind) {
        return kind == 21;
    }

    @Nullable
    public static FcrBarrelPose resolve(Level level, BlockPos rackPos, float partialTick) {
        if (level == null || rackPos == null) return null;
        CannonScopeAimSample sample = CannonScopeAim.sample(level, rackPos, partialTick);
        if (sample != null) {
            // 略沿炮口前移，减少炮身遮挡
            Vec3 tip = sample.tip().add(sample.look().scale(sample.assembled() ? 1.2 : 0.6));
            return new FcrBarrelPose(tip, sample.yawDeg(), sample.pitchDeg(), sample.assembled());
        }
        BlockEntity telBe = ExistingBlockEntities.get(level, rackPos);
        PitchOrientedContraptionEntity nested = OrdinanceTelFcr.firstAa(telBe);
        if (nested != null && nested.isAlive()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, rackPos);
            Vec3 look = CannonScopeAim.worldLookFromPoce(nested, partialTick, ship);
            if (look.lengthSqr() < 1e-8) look = new Vec3(0, 0, 1);
            else look = look.normalize();
            Vec3 tip = nested.toGlobalVector(new Vec3(0.5, 0.5, 0.5), partialTick).add(look.scale(1.2));
            return new FcrBarrelPose(tip, CannonScopeAim.yawFromLook(look), CannonScopeAim.pitchFromLook(look), true);
        }
        // 未上炮座的发射器：用方块朝向做占位（不抓实景也可显示方位）
        BlockEntity be = ExistingBlockEntities.get(level, rackPos);
        BlockState state = be != null ? be.getBlockState() : ExistingBlockEntities.blockState(level, rackPos);
        Direction facing = Direction.NORTH;
        if (state != null) {
            var prop = state.getBlock().getStateDefinition().getProperty("facing");
            if (prop instanceof DirectionProperty dp) {
                facing = state.getValue(dp);
            }
        }
        Vec3 look = new Vec3(facing.getStepX(), facing.getStepY() + 0.05, facing.getStepZ()).normalize();
        Vec3 tip = Vec3.atCenterOf(rackPos).add(look.scale(1.5));
        float yaw = CannonScopeAim.yawFromLook(look);
        float pitch = CannonScopeAim.pitchFromLook(look);
        return new FcrBarrelPose(tip, yaw, pitch, false);
    }

    /** 仅 CBC 炮座组装后才值得离屏抓帧 */
    public static boolean shouldCapture(Level level, BlockPos rackPos) {
        if (level == null || rackPos == null) return false;
        BlockEntity be = ExistingBlockEntities.get(level, rackPos);
        if (CannonScopeAim.isMount(be) && CannonScopeAim.isAssembled(be)) return true;
        return OrdinanceTelFcr.firstAa(be) != null;
    }
}
