package com.yourname.radaraddon.minefield;

import com.yourname.radaraddon.bread.cannon.MountableWeaponRack;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * 布雷航弹：接近地面后抛出 30 枚可见地雷，落地写入幽灵雷场（只渲染模型，不占方块）。
 * 不种在 VS 船坞块上。禁止 FakeLevel。
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class GhostMineServer {
    public static final int PER_BOMB = 30;
    public static final int AGL_MIN = 8;
    public static final int AGL_MAX = 96;
    public static final int AGL_DEFAULT = 40;
    public static final int AGL_STEP = 4;
    public static final long TTL_TICKS = 20L * 60L * 60L * 5L;
    public static final int ARM_TICKS = 40;
    private static final double GOLDEN = 2.399963229728653;
    private static boolean pulseResolved;
    private static java.lang.reflect.Method pulseTick;
    private static java.lang.reflect.Method pulseLogin;
    private static java.lang.reflect.Method pulseDetonate;
    private static java.lang.reflect.Method pulsePlant;

    private GhostMineServer() {}

    private static void resolvePulse() {
        if (pulseResolved) {
            return;
        }
        pulseResolved = true;
        try {
            Class<?> c = Class.forName("com.yourname.radaraddon.minefield.GhostMinePulse", true,
                    GhostMineServer.class.getClassLoader());
            pulseTick = c.getMethod("tick", ServerLevel.class);
            pulseLogin = c.getMethod("onLogin", ServerPlayer.class);
            pulseDetonate = c.getMethod("tryDetonateNearest", ServerPlayer.class);
            pulsePlant = c.getMethod("plantGhost", ServerLevel.class, BlockPos.class, GhostMineKind.class, UUID.class);
        } catch (Throwable ignored) {
        }
    }

    public static int clampAgl(int v) {
        int x = Mth.clamp(v, AGL_MIN, AGL_MAX);
        int steps = Math.round((x - AGL_MIN) / (float) AGL_STEP);
        return AGL_MIN + steps * AGL_STEP;
    }

    public static int stepOfAgl(int agl) {
        return Mth.clamp((clampAgl(agl) - AGL_MIN) / AGL_STEP, 0, 22);
    }

    public static int aglOfStep(int step) {
        return AGL_MIN + Mth.clamp(step, 0, 22) * AGL_STEP;
    }

    public static double fieldRadius(int agl) {
        return Mth.clamp(clampAgl(agl) * 0.40, 5.0, 48.0);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        try {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            if (!(event.level instanceof ServerLevel sl)) {
                return;
            }
            if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
                return;
            }
            resolvePulse();
            if (pulseTick != null) {
                pulseTick.invoke(null, sl);
            }
        } catch (Throwable ignored) {
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        try {
            if (!(event.getEntity() instanceof ServerPlayer sp)) {
                return;
            }
            if (!(sp.level() instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
                return;
            }
            resolvePulse();
            if (pulseLogin != null) {
                pulseLogin.invoke(null, sp);
            }
        } catch (Throwable ignored) {
        }
    }

    @SubscribeEvent
    public static void onEmptyHand(PlayerInteractEvent.RightClickEmpty event) {
        try {
            if (event.getLevel().isClientSide()) {
                return;
            }
            if (!(event.getEntity() instanceof ServerPlayer sp)) {
                return;
            }
            if (event.getItemStack() != null && !event.getItemStack().isEmpty()) {
                return;
            }
            resolvePulse();
            if (pulseDetonate != null) {
                pulseDetonate.invoke(null, sp);
            }
        } catch (Throwable ignored) {
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        try {
            if (event.getLevel().isClientSide() || event.isCanceled()) {
                return;
            }
            if (!(event.getEntity() instanceof ServerPlayer sp)) {
                return;
            }
            if (event.getItemStack() != null && !event.getItemStack().isEmpty()) {
                return;
            }
            resolvePulse();
            if (pulseDetonate != null) {
                pulseDetonate.invoke(null, sp);
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean plantGhost(ServerLevel sl, BlockPos pos, GhostMineKind kind, UUID owner) {
        if (sl == null || pos == null || kind == null) {
            return false;
        }
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            return false;
        }
        if (shipVoxelAt(sl, pos)) {
            return false;
        }
        try {
            resolvePulse();
            if (pulsePlant == null) {
                return false;
            }
            Object raw = pulsePlant.invoke(null, sl, pos, kind, owner);
            return raw instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void scatter(ServerLevel level, Vec3 origin, GhostMineKind kind, int agl, UUID owner) {
        if (level == null || origin == null || kind == null) {
            return;
        }
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return;
        }
        double radius = fieldRadius(agl);
        puffOpen(level, origin);
        for (int i = 0; i < PER_BOMB; i++) {
            double u = (i + 0.5) / PER_BOMB;
            double r = Math.sqrt(u) * radius;
            double ang = i * GOLDEN;
            double ox = Math.cos(ang) * r;
            double oz = Math.sin(ang) * r;
            MineCanisterEntity can = new MineCanisterEntity(
                    MianbaosModernwarfareModEntities.AIRMINECANISTER.get(), level);
            can.setPos(origin.x + ox * 0.08, origin.y + 0.15, origin.z + oz * 0.08);
            can.setMineKind(kind);
            double out = 0.18 + u * 0.35;
            can.setDeltaMovement(Math.cos(ang) * out, -0.35 - u * 0.12, Math.sin(ang) * out);
            can.noPhysics = true;
            can.hasImpulse = true;
            level.addFreshEntity(can);
        }
    }

    public static boolean canPlantAt(ServerLevel sl, BlockPos pos, double x, double y, double z) {
        return findPlantPos(sl, x, y, z) != null;
    }

    /**
     * 只认世界方块格上的船坞坐标。飞机 AABB 罩到地面时不能当成“雷在机上”。
     */
    public static boolean onAirborneShip(ServerLevel sl, double x, double y, double z) {
        if (sl == null) {
            return false;
        }
        return shipVoxelAt(sl, BlockPos.containing(x, y, z));
    }

    public static boolean shipVoxelAt(ServerLevel sl, BlockPos pos) {
        if (sl == null || pos == null) {
            return false;
        }
        return VS2ReflectionHelper.getShipManagingPos(sl, pos) != null;
    }

    @Nullable
    public static BlockPos findPlantPos(ServerLevel sl, double x, double y, double z) {
        if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            return null;
        }
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int cx = bx >> 4;
        int cz = bz >> 4;
        if (VS2ReflectionHelper.chunkRegionTouchesShipyard(sl, cx, cz, 0)) {
            return null;
        }
        LevelChunk chunk = sl.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) {
            return null;
        }
        int surface = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx & 15, bz & 15);
        int fromY = Mth.floor(y);
        int top = Mth.clamp(Math.max(fromY, surface) + 2, sl.getMinBuildHeight() + 1, sl.getMaxBuildHeight() - 2);
        int bot = Math.max(sl.getMinBuildHeight() + 1, Math.min(fromY, surface) - 6);
        for (int iy = top; iy >= bot; iy--) {
            BlockPos air = new BlockPos(bx, iy, bz);
            BlockPos floor = air.below();
            if (shipVoxelAt(sl, air) || shipVoxelAt(sl, floor)) {
                continue;
            }
            BlockState st = sl.getBlockState(air);
            if (!(st.isAir() || st.canBeReplaced() || st.liquid())) {
                continue;
            }
            BlockState under = sl.getBlockState(floor);
            boolean solid = !under.isAir() && !under.getCollisionShape(sl, floor).isEmpty();
            if (solid || under.liquid()) {
                if (st.liquid() && (under.liquid() || solid)) {
                    return air;
                }
                return air;
            }
        }
        BlockPos atSurface = new BlockPos(bx, surface, bz);
        if (!shipVoxelAt(sl, atSurface)) {
            BlockState st = sl.getBlockState(atSurface);
            if (st.isAir() || st.canBeReplaced() || st.liquid()) {
                return atSurface;
            }
            BlockPos above = atSurface.above();
            BlockState up = sl.getBlockState(above);
            if (!shipVoxelAt(sl, above) && (up.isAir() || up.canBeReplaced())) {
                return above;
            }
        }
        return null;
    }

    public static double terrainY(ServerLevel sl, double x, double z) {
        int cx = Mth.floor(x) >> 4;
        int cz = Mth.floor(z) >> 4;
        LevelChunk chunk = sl.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) {
            return Double.NaN;
        }
        int lx = Mth.floor(x) & 15;
        int lz = Mth.floor(z) & 15;
        return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, lz);
    }

    public static void adjustAgl(ServerPlayer player, BlockPos pos, int delta) {
        if (player == null || pos == null || !(player.level() instanceof ServerLevel sl)) {
            return;
        }
        BlockState state = sl.getBlockState(pos);
        if (!(state.getBlock() instanceof MineDispenserRackBlock)) {
            return;
        }
        int next = clampAgl(MineDispenserRackBlock.aglOf(state) + delta);
        applyAgl(sl, pos, next);
        double r = fieldRadius(next);
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                "message.radaraddon.airmine_agl", next, (int) Math.round(r)), true);
    }

    public static void applyAgl(ServerLevel sl, BlockPos pos, int agl) {
        if (sl == null || pos == null) {
            return;
        }
        int next = clampAgl(agl);
        BlockState state = sl.getBlockState(pos);
        if (state.getBlock() instanceof MineDispenserRackBlock) {
            sl.setBlock(pos, MineDispenserRackBlock.withAgl(state, next), 3);
        }
        if (sl.getBlockEntity(pos) instanceof MineDispenserRackBlockEntity be) {
            be.setScatterAgl(next);
        }
        com.yourname.radaraddon.aam.AamRackSettings.Data d = com.yourname.radaraddon.aam.RackTune.read(sl, pos);
        com.yourname.radaraddon.aam.RackTune.write(sl, pos,
                new com.yourname.radaraddon.aam.AamRackSettings.Data(d.igniteTicks(), d.pitchDeg(), d.fuseTicks(), next));
    }

    public static boolean dropFromRack(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world,BlockPos.containing(x,y,z))) return false;
        if (!(world instanceof ServerLevel sl)) {
            return false;
        }
        BlockPos rackPos = BlockPos.containing(x, y, z);
        BlockState state = sl.getBlockState(rackPos);
        if (!(state.getBlock() instanceof MineDispenserRackBlock rack)) {
            return false;
        }
        int agl = scatterAglOf(sl, rackPos, state);
        RackLaunchSpawn launch = RackVsLaunch.resolveBombDrop(world, x, y, z);
        Projectile spawned = McreatorArrow.of(new MineDispenserTansheEntity(
                MianbaosModernwarfareModEntities.AIRMINETANSHE.get(), sl), 20, 5);
        spawned.setPos(launch.x(), launch.y(), launch.z());
        if (spawned instanceof MineDispenserTansheEntity mine) {
            mine.setMineKind(rack.kind);
            mine.setScatterAgl(agl);
        }
        RackVsLaunch.tagBombDrop(spawned, sl, rackPos, launch);
        if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(sl,rackPos,spawned)) return false;
        sl.setBlock(rackPos, MountableWeaponRack.copyFacing(state,
                MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState()), 3);
        return true;
    }

    public static int scatterAglOf(LevelAccessor world, BlockPos pos, BlockState state) {
        int agl = MineDispenserRackBlock.aglOf(state);
        if (world instanceof ServerLevel sl && sl.getBlockEntity(pos) instanceof MineDispenserRackBlockEntity be) {
            agl = be.scatterAgl();
        }
        return clampAgl(agl);
    }

    private static void puffOpen(ServerLevel level, Vec3 origin) {
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, origin.x, origin.y, origin.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.EXPLOSION, origin.x, origin.y, origin.z, 12, 0.8, 0.5, 0.8, 0.04);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, origin.x, origin.y, origin.z, 40, 1.6, 0.7, 1.6, 0.06);
        level.sendParticles(ParticleTypes.CLOUD, origin.x, origin.y, origin.z, 28, 1.4, 0.5, 1.4, 0.10);
        var small = MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get();
        if (small != null) {
            level.sendParticles(small, origin.x, origin.y, origin.z, 16, 1.1, 0.6, 1.1, 0.08);
        }
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 4.0F, 1.15F);
        var far = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "new_little_bomb_explode"));
        if (far != null) {
            level.playSound(null, origin.x, origin.y, origin.z, far, SoundSource.BLOCKS, 6.0F, 1.1F);
        }
    }
}
