package com.yourname.radaraddon.cannon.lance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * LANCE-1：光矛的电从 CBC 炮座六面相邻的供电方块取（创造电池、电池、蓄电器等可放电方块）。
 * 用户 11-06：不能把炮座变成 FE 容器（不再给炮座挂 ForgeCapabilities.ENERGY），否则别的模组认不出炮座是功能方块。
 * 所以炮座本身不收电；光矛在服务端为每个炮座记一个不存档的缓存，低于半满时从相邻方块拉电。
 * 旧存档炮座 ForgeCaps 里的 radaraddon:light_lance_energy 键没人认领，Forge 读档时忽略、下次存档自然消失。
 */
public final class LanceEnergyAttach {
    /** 炮座 BE → 光矛缓存（弱引用：炮座卸载/拆掉即随 BE 回收；不存档）。只在服务端线程访问。 */
    private static final Map<BlockEntity, LanceEnergyStorage> BUFFERS = new WeakHashMap<>();

    private LanceEnergyAttach() {}

    /** 光矛取电：炮座相邻的供电方块 → 本模组缓存 → 光矛。 */
    public static LanceCore.Energy energyOf(BlockEntity mount) {
        if (mount == null || mount.getLevel() == null || mount.getLevel().isClientSide) return amount -> false;
        LanceEnergyStorage own = BUFFERS.computeIfAbsent(mount, m -> new LanceEnergyStorage());
        pull(mount, own);
        return own::takeExact;
    }

    /** 低于半满时从六面相邻方块拉电（只读已加载区块里的 BE；不从别的炮座拉）。 */
    static void pull(BlockEntity mount, LanceEnergyStorage own) {
        if (own.getEnergyStored() >= own.getMaxEnergyStored() / 2) return;
        Level level = mount.getLevel();
        if (level == null || level.isClientSide) return;
        if (mount instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity ring) {
            for (BlockPos cell : ring.footprint()) {
                if (pullNeighbors(level, cell, own)) return;
            }
            for (BlockPos liveCell : ring.liveCells()) {
                if (pullFromPos(level, liveCell, null, own)) return;
                if (pullNeighbors(level, liveCell, own)) return;
            }
            if (level instanceof net.minecraft.server.level.ServerLevel sl) {
                Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(sl, ring.getBlockPos());
                if (ship != null) {
                    com.yourname.radaraddon.crew.CrewShipScan.forEach(sl, ship, be -> {
                        if (own.getEnergyStored() >= own.getMaxEnergyStored() / 2) return;
                        if (be == null || be == mount || be instanceof CannonMountBlockEntity) return;
                        pullFromBe(be, null, own);
                    });
                }
            }
            return;
        }
        pullNeighbors(level, mount.getBlockPos(), own);
    }

    private static boolean pullNeighbors(Level level, BlockPos pos, LanceEnergyStorage own) {
        for (Direction d : Direction.values()) {
            if (pullFromPos(level, pos.relative(d), d.getOpposite(), own)) return true;
        }
        return false;
    }

    private static boolean pullFromPos(Level level, BlockPos n, Direction side, LanceEnergyStorage own) {
        int room = Math.min(own.room(), LanceTuning.MAX_RECEIVE_FE);
        if (room <= 0) return true;
        if (!level.isLoaded(n)) return false;
        BlockEntity be = level.getBlockEntity(n);
        if (be == null || be instanceof CannonMountBlockEntity) return false;
        return pullFromBe(be, side, own);
    }

    private static boolean pullFromBe(BlockEntity be, Direction side, LanceEnergyStorage own) {
        int room = Math.min(own.room(), LanceTuning.MAX_RECEIVE_FE);
        if (room <= 0) return true;
        IEnergyStorage src = be.getCapability(ForgeCapabilities.ENERGY, side).resolve().orElse(null);
        if (src == null && side != null) {
            src = be.getCapability(ForgeCapabilities.ENERGY, null).resolve().orElse(null);
        }
        if (src == null || !src.canExtract()) return false;
        int got = src.extractEnergy(room, false);
        if (got > 0) own.receiveEnergy(got, false);
        return own.getEnergyStored() >= own.getMaxEnergyStored() / 2;
    }
}
