package com.yourname.radaraddon;

import com.yourname.radaraddon.bread.block.CruisemissilerackBlock;
import com.yourname.radaraddon.bread.block.EarthpenetratorbombrackBlock;
import com.yourname.radaraddon.bread.block.Jdam1rackBlock;
import com.yourname.radaraddon.bread.block.Jdam2rackBlock;
import com.yourname.radaraddon.bread.block.GlidebombrackBlock;
import com.yourname.radaraddon.bread.block.Mixedglidebomb1Block;
import com.yourname.radaraddon.bread.block.Mixedglidebomb2Block;
import com.yourname.radaraddon.bread.block.Mixedglidebomb3Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack1Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack2Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack3Block;
import com.yourname.radaraddon.bread.block.MissilerackBlock;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile1Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile2Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile3Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile4Block;
import com.yourname.radaraddon.bread.entity.MissiletansheEntity;
import com.yourname.radaraddon.bread.block.NuclearbombrackBlock;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.CruisemissilerackgoProcedure;
import com.yourname.radaraddon.bread.procedures.EarthpenetratorBombrackgoProcedure;
import com.yourname.radaraddon.bread.procedures.Jdam1rackgoProcedure;
import com.yourname.radaraddon.bread.procedures.Jdam2rackgoProcedure;
import com.yourname.radaraddon.bread.procedures.Glide_bomb_goProcedure;
import com.yourname.radaraddon.bread.procedures.Mixed_glide_bomb_rack_goProcedure;
import com.yourname.radaraddon.bread.procedures.MixedjdamrackfireProcedure;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * 激光挂架直接发射（不依赖红石 / forceload 指令）。
 */
public final class LaserPodRackFire {

    private LaserPodRackFire() {}

    public static boolean fireDirect(ServerLevel sl, BlockPos rackPos) {
        if (sl == null || rackPos == null) return false;
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(sl,rackPos)) return false;
        BlockState state = sl.getBlockState(rackPos);
        Block b = state.getBlock();
        if (b instanceof com.yourname.radaraddon.bread.block.Lmur305RackBlock)
            return LaserPodRackScan.fire(sl, rackPos);

        // 航弹 / 巡航 / 钻地：完全走面包挂架流程
        if (b == MianbaosModernwarfareModBlocks.JDAM_1RACK.get() || b instanceof Jdam1rackBlock) {
            Jdam1rackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.JDAM_2RACK.get() || b instanceof Jdam2rackBlock) {
            Jdam2rackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_3.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_2.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_1.get()
                || b instanceof Mixedjdamrack1Block
                || b instanceof Mixedjdamrack2Block
                || b instanceof Mixedjdamrack3Block) {
            MixedjdamrackfireProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.GLIDEBOMBRACK.get() || b instanceof GlidebombrackBlock) {
            Glide_bomb_goProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_3.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_2.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_1.get()
                || b instanceof Mixedglidebomb1Block
                || b instanceof Mixedglidebomb2Block
                || b instanceof Mixedglidebomb3Block) {
            Mixed_glide_bomb_rack_goProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.CRUISEMISSILERACK.get() || b instanceof CruisemissilerackBlock) {
            CruisemissilerackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.EARTHPENETRATORBOMBRACK.get()
                || b instanceof EarthpenetratorbombrackBlock) {
            EarthpenetratorBombrackgoProcedure.execute(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
            return true;
        }
        if (b instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombRackBlock hb) {
            com.yourname.radaraddon.munitions.heavy.HeavyBombDrop.execute(sl, rackPos, hb.type); // same drop as the redstone path
            return true;
        }
        if (b == MianbaosModernwarfareModBlocks.NUCLEARBOMBRACK.get() || b instanceof NuclearbombrackBlock) {
            com.yourname.radaraddon.bread.procedures.Nuclear_bomb_rack_dropProcedure.execute(
                    sl, rackPos.getX(), rackPos.getY(), rackPos.getZ(), true);
            return true;
        }
        if (RocketpodOps.isFamily(b)) {
            return RocketpodOps.fire(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ());
        }

        boolean laserRack = b == MianbaosModernwarfareModBlocks.LASER_GUIDED_MISSILE_RACK.get()
                || b instanceof MissilerackBlock
                || b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_4.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_3.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_2.get()
                || b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_1.get()
                || b instanceof Mixedracklasermissile4Block
                || b instanceof Mixedracklasermissile3Block
                || b instanceof Mixedracklasermissile2Block
                || b instanceof Mixedracklasermissile1Block;
        if (!laserRack) {
            return com.yourname.radaraddon.bread.cannon.ContraptionRackAccess.tryFire(sl, rackPos);
        }

        playMissileLaunch(sl, rackPos);

        RackLaunchSpawn launch = RackVsLaunch.resolveSeat(sl, rackPos.getX(), rackPos.getY(), rackPos.getZ(), 0.05);
        AbstractArrow missile = new MissiletansheEntity(MianbaosModernwarfareModEntities.MISSILETANSHE.get(), sl);
        missile.setBaseDamage(20);
        missile.setKnockback(5);
        missile.setSilent(true);
        missile.setPos(launch.x(), launch.y(), launch.z());
        missile.shoot(launch.dx(), launch.dy(), launch.dz(), 1f, 0f);
        RackVsLaunch.stampShipVelocityBeforeSpawn(missile, sl, rackPos);
        if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(sl,rackPos,missile)) return false;

        if (b == MianbaosModernwarfareModBlocks.LASER_GUIDED_MISSILE_RACK.get()
                || b instanceof MissilerackBlock) {
            swapPreserve(sl, rackPos, MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState());
        } else if (b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_4.get()
                || b instanceof Mixedracklasermissile4Block) {
            swapPreserve(sl, rackPos, MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_3.get().defaultBlockState());
        } else if (b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_3.get()
                || b instanceof Mixedracklasermissile3Block) {
            swapPreserve(sl, rackPos, MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_2.get().defaultBlockState());
        } else if (b == MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_2.get()
                || b instanceof Mixedracklasermissile2Block) {
            swapPreserve(sl, rackPos, MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_1.get().defaultBlockState());
        } else {
            swapPreserve(sl, rackPos, MianbaosModernwarfareModBlocks.MIXEDRACK.get().defaultBlockState());
        }
        return true;
    }

    private static void playMissileLaunch(ServerLevel sl, BlockPos rackPos) {
        try {
            var sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher"));
            if (sound != null) {
                sl.playSound(null, rackPos, sound, SoundSource.BLOCKS, 5f, 0.8f);
            } else {
                sl.playSound(null, rackPos, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 3f, 0.8f);
            }
        } catch (Throwable t) {
            sl.playSound(null, rackPos, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 3f, 0.8f);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void swapPreserve(ServerLevel sl, BlockPos pos, BlockState neu) {
        BlockState old = sl.getBlockState(pos);
        for (Map.Entry<Property<?>, Comparable<?>> e : old.getValues().entrySet()) {
            Property prop = neu.getBlock().getStateDefinition().getProperty(e.getKey().getName());
            if (prop != null && neu.hasProperty(prop)) {
                try {
                    neu = neu.setValue(prop, (Comparable) e.getValue());
                } catch (Exception ignored) {
                }
            }
        }
        BlockEntity be = sl.getBlockEntity(pos);
        CompoundTag nbt = be != null ? be.saveWithFullMetadata() : null;
        if (be != null) be.setRemoved();
        sl.setBlock(pos, neu, 3);
        if (nbt != null) {
            BlockEntity neuBe = sl.getBlockEntity(pos);
            if (neuBe != null) {
                try {
                    neuBe.load(nbt);
                } catch (Exception ignored) {
                }
            }
        }
    }
}
