package com.yourname.radaraddon.cannon.lance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;

/**
 * LANCE-1：给 CBC 炮座加 FE 输入口（电缆/电池推进来即可），光矛开火只耗这里的电。
 * 被动电池（不会主动推电的创造电池等）也能用：光矛工作时每 tick 从炮座六面相邻可放电方块拉电补到半满以上。
 */
public final class LanceEnergyAttach {
    public static final ResourceLocation KEY = new ResourceLocation("radaraddon", "light_lance_energy");

    private LanceEnergyAttach() {}

    @SubscribeEvent
    public static void attach(AttachCapabilitiesEvent<BlockEntity> event) {
        if (!(event.getObject() instanceof CannonMountBlockEntity)) return;
        LanceEnergyProvider provider = new LanceEnergyProvider();
        event.addCapability(KEY, provider);
        event.addListener(provider.lazy::invalidate);
    }

    /** 炮座上本模组的电池；别的模组若也给炮座挂了 FE 能力，用它（只能按 IEnergyStorage 取）。 */
    public static LanceCore.Energy energyOf(BlockEntity mount) {
        if (mount == null) return amount -> false;
        IEnergyStorage es = mount.getCapability(ForgeCapabilities.ENERGY).resolve().orElse(null);
        if (es == null) return amount -> false;
        if (es instanceof LanceEnergyStorage own) {
            pull(mount, own);
            return own::takeExact;
        }
        return amount -> {
            if (amount <= 0) return true;
            if (amount > Integer.MAX_VALUE || es.extractEnergy((int) amount, true) < amount) return false;
            es.extractEnergy((int) amount, false);
            return true;
        };
    }

    /** 低于半满时从六面相邻方块拉电（只读已加载区块里的 BE）。 */
    static void pull(BlockEntity mount, LanceEnergyStorage own) {
        if (own.getEnergyStored() >= own.getMaxEnergyStored() / 2) return;
        Level level = mount.getLevel();
        if (level == null || level.isClientSide) return;
        BlockPos pos = mount.getBlockPos();
        for (Direction d : Direction.values()) {
            int room = Math.min(own.room(), LanceTuning.MAX_RECEIVE_FE);
            if (room <= 0) return;
            BlockPos n = pos.relative(d);
            if (!level.isLoaded(n)) continue;
            BlockEntity be = level.getBlockEntity(n);
            if (be == null || be instanceof CannonMountBlockEntity) continue;
            IEnergyStorage src = be.getCapability(ForgeCapabilities.ENERGY, d.getOpposite()).resolve().orElse(null);
            if (src == null || !src.canExtract()) continue;
            int got = src.extractEnergy(room, false);
            if (got > 0) own.receiveEnergy(got, false);
        }
    }
}
