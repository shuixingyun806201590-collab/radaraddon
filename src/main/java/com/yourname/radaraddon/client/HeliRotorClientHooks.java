package com.yourname.radaraddon.client;

import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.network.RotorSpinSyncPacket;
import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 旋翼客户端音效/扬尘。由 {@link HeliRotorBlockEntity} 经反射调用，避免专用服常量池引用本类。
 * RS-1：扬尘只在客户端按（服务端下发的）转速比生成，服务端不再 sendParticles；所有附近客户端同一来源。
 */
@OnlyIn(Dist.CLIENT)
public final class HeliRotorClientHooks {

    private static final double DUST_MAX_HEIGHT = 24.0;
    private static final double DUST_MIN_CLEARANCE = 1.5;

    private HeliRotorClientHooks() {}

    /** RS-1：{@link RotorSpinSyncPacket}（经 SafeClientDispatch 反射）。区块不在就丢，不加载。 */
    public static void applySpin(RotorSpinSyncPacket pkt) {
        if (pkt == null || pkt.pos == null) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !level.hasChunkAt(pkt.pos)) return;
        BlockEntity be = level.getBlockEntity(pkt.pos);
        if (be instanceof HeliRotorBlockEntity rotor) {
            rotor.applySyncedSpin(pkt.spinMilli / 1000f);
        }
    }

    public static void onTick(HeliRotorBlockEntity be, Level level, BlockPos pos) {
        if (be == null || level == null || !level.isClientSide) return;
        if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        if (be.getThrottle() > 0.02f || be.spinRatio() > 0.03f) {
            HeliRotorClientSounds.ensurePlaying(be);
        }
        if (be.spinRatio() > 0.2f && !be.kind().isTail() && level.getGameTime() % 3 == 0) {
            spawnDustClient(level, pos, be.spinRatio());
        }
    }

    private static void spawnDustClient(Level level, BlockPos rotorPos, float spin) {
        if (!(level instanceof ClientLevel cl)) return;

        Vec3 world = Vec3.atCenterOf(rotorPos);
        try {
            Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(level, rotorPos);
            if (ship != null) {
                Vec3 w = com.yourname.radaraddon.vs2.VS2ReflectionHelper.shipyardPosToWorld(
                        ship, rotorPos.getX() + 0.5, rotorPos.getY() + 0.5, rotorPos.getZ() + 0.5);
                if (w != null) world = w;
            }
        } catch (Throwable ignored) {}

        int gx = Mth.floor(world.x);
        int gz = Mth.floor(world.z);
        if (!level.hasChunk(gx >> 4, gz >> 4)) return;

        double groundY = findTerrainY(level, gx, gz, world.y);
        if (Double.isNaN(groundY)) return;

        double clearance = world.y - groundY;
        if (clearance < DUST_MIN_CLEARANCE || clearance > DUST_MAX_HEIGHT) return;

        double strength = spin * (1.0 - clearance / DUST_MAX_HEIGHT);
        if (strength < 0.1) return;

        // 原服务端那份的密度（RS-1 前看得到扬尘的人看到的是服务端 + 客户端两份）
        var rand = level.random;
        int n = Mth.clamp((int) (16 + strength * 36), 14, 52);
        double discR = 3.5 + strength * 7.0;
        double blow = 0.28 + strength * 0.75;
        double cy = groundY + 0.12;
        for (int i = 0; i < n; i++) {
            double angle = rand.nextDouble() * Mth.TWO_PI;
            double r = Math.sqrt(rand.nextDouble()) * discR;
            double px = world.x + Math.cos(angle) * r;
            double pz = world.z + Math.sin(angle) * r;
            double speed = blow * (0.55 + rand.nextDouble() * 0.85);
            double vx = Math.cos(angle) * speed;
            double vz = Math.sin(angle) * speed;
            double vy = 0.02 + rand.nextDouble() * 0.07 * strength;

            cl.addParticle(ModParticles.ROTOR_DUST.get(), px, cy, pz, vx, vy, vz);
            if ((i & 1) == 0) {
                cl.addParticle(ModParticles.ROTOR_DUST.get(),
                        px, cy + 0.05, pz, vx * 0.85, vy * 1.1, vz * 0.85);
            }
            if (strength > 0.25 && (i % 3) == 0) {
                cl.addParticle(ModParticles.ROTOR_SAND.get(),
                        px, cy, pz, vx * 1.25, vy * 0.45, vz * 1.25);
            }
        }
    }

    private static double findTerrainY(Level level, int gx, int gz, double rotorWorldY) {
        int hm = level.getHeight(Heightmap.Types.MOTION_BLOCKING, gx, gz);
        if (hm > level.getMinBuildHeight() && (rotorWorldY - hm) <= DUST_MAX_HEIGHT + 2) {
            return hm;
        }
        int startY = Math.min(Mth.floor(rotorWorldY) - 1, level.getMaxBuildHeight() - 1);
        int minY = Math.max(level.getMinBuildHeight(), startY - (int) DUST_MAX_HEIGHT - 2);
        for (int y = startY; y >= minY; y--) {
            BlockPos p = new BlockPos(gx, y, gz);
            BlockState st = level.getBlockState(p);
            if (st.isAir()) continue;
            if (st.getCollisionShape(level, p).isEmpty() && st.getFluidState().isEmpty()) continue;
            return y + 1.0;
        }
        return Double.NaN;
    }
}
