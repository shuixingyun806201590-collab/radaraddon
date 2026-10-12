package com.yourname.radaraddon.blocks.rocket_rack;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.munitions.rocket.HeavyRocketProjectile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.lang.reflect.Method;

/**
 * 4 槽火箭弹挂架 —— 重型火箭始终可用；CBCMS 挂架弹为软依赖（反射）。
 */
public class RocketRackBlockEntity extends BlockEntity {
    public static final int SLOTS = 4;
    public static final int SLOT_LIMIT = 1;

    private static final String CBCMS_FUZED =
            "com.cainiao1053.cbcmoreshells.munitions.racked_projectile.FuzedRackedProjectileBlock";

    private static Class<?> fuzedBlockClass;
    private static Method mGetProjectile;
    private static Method mExtraInitVel;
    private static Method mVerticalInitVelRefine;
    private static Method mPlaySoundForLaunching;
    private static boolean cbcmsReflectTried;

    public boolean wasPowered = false;

    private final ItemStackHandler handler = new ItemStackHandler(SLOTS) {
        @Override
        protected int getStackLimit(int slot, @Nonnull ItemStack stack) {
            return SLOT_LIMIT;
        }

        @Override
        public boolean isItemValid(int slot, @Nonnull ItemStack stack) {
            if (stack.isEmpty()) return true;
            if (stack.getItem() == RadarAddonMod.HEAVY_ROCKET_ITEM.get()) return true;
            if (!(stack.getItem() instanceof BlockItem bi)) return false;
            return isCbcmsFuzedBlock(bi.getBlock());
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            if (level != null && !level.isClientSide) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    };

    private final LazyOptional<IItemHandler> capability = LazyOptional.of(() -> handler);

    public RocketRackBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.ROCKET_RACK_ENTITY.get(), pos, state);
    }

    @Nonnull
    @Override
    public <T> LazyOptional<T> getCapability(@Nonnull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return capability.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        capability.invalidate();
    }

    @Override
    public void load(@Nonnull CompoundTag tag) {
        super.load(tag);
        handler.deserializeNBT(tag.getCompound("Inventory"));
        wasPowered = tag.getBoolean("WasPowered");
    }

    @Override
    protected void saveAdditional(@Nonnull CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Inventory", handler.serializeNBT());
        tag.putBoolean("WasPowered", wasPowered);
    }

    @Nullable
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Nonnull
    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.put("Inventory", handler.serializeNBT());
        return tag;
    }

    public ItemStackHandler getInventory() {
        return handler;
    }

    public void launchNext() {
        if (level == null || level.isClientSide) return;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (stack.isEmpty()) continue;

            if (stack.getItem() == RadarAddonMod.HEAVY_ROCKET_ITEM.get()) {
                launchHeavyRocket(stack, i);
                break;
            }

            if (stack.getItem() instanceof BlockItem bi && isCbcmsFuzedBlock(bi.getBlock())) {
                if (tryLaunchCbcms(bi.getBlock(), stack, i)) break;
            }
        }
    }

    private boolean tryLaunchCbcms(Block block, ItemStack stack, int slot) {
        ensureCbcmsReflect();
        if (fuzedBlockClass == null || mGetProjectile == null) return false;
        try {
            Entity projectile = (Entity) mGetProjectile.invoke(block, level, stack);
            if (projectile == null) return false;

            Direction facing = getBlockState().getValue(RocketRackBlock.FACING);
            Vec3 launchPos = Vec3.atCenterOf(worldPosition)
                    .add(Vec3.atLowerCornerOf(facing.getNormal()).scale(0.6));
            projectile.setPos(launchPos.x, launchPos.y, launchPos.z);

            float baseVel = 2.0f;
            float extraVel = mExtraInitVel != null ? ((Number) mExtraInitVel.invoke(block)).floatValue() : 0f;
            float verticalRefine = mVerticalInitVelRefine != null
                    ? ((Number) mVerticalInitVelRefine.invoke(block)).floatValue() : 0f;
            Vec3 dir = Vec3.atLowerCornerOf(facing.getNormal());
            Vec3 initVel = dir.scale(baseVel + extraVel);
            initVel = new Vec3(initVel.x, initVel.y + verticalRefine, initVel.z);
            projectile.setDeltaMovement(initVel);

            RackVsLaunch.stampShipVelocityBeforeSpawn(projectile, level, worldPosition);
            level.addFreshEntity(projectile);
            handler.setStackInSlot(slot, ItemStack.EMPTY);
            setChanged();
            if (mPlaySoundForLaunching != null) {
                mPlaySoundForLaunching.invoke(block, level, worldPosition);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isCbcmsFuzedBlock(Block block) {
        if (block == null || !ModList.get().isLoaded("cbcmoreshells")) return false;
        ensureCbcmsReflect();
        return fuzedBlockClass != null && fuzedBlockClass.isInstance(block);
    }

    private static void ensureCbcmsReflect() {
        if (cbcmsReflectTried) return;
        cbcmsReflectTried = true;
        if (!ModList.get().isLoaded("cbcmoreshells")) return;
        try {
            fuzedBlockClass = Class.forName(CBCMS_FUZED);
            mGetProjectile = fuzedBlockClass.getMethod("getProjectile", Level.class, ItemStack.class);
            try {
                mExtraInitVel = fuzedBlockClass.getMethod("extraInitVel");
            } catch (NoSuchMethodException ignored) {}
            try {
                mVerticalInitVelRefine = fuzedBlockClass.getMethod("getVerticalInitVelRefine");
            } catch (NoSuchMethodException ignored) {}
            try {
                mPlaySoundForLaunching = fuzedBlockClass.getMethod("playSoundForLaunching", Level.class, BlockPos.class);
            } catch (NoSuchMethodException ignored) {}
        } catch (Throwable t) {
            fuzedBlockClass = null;
        }
    }

    private void launchHeavyRocket(ItemStack stack, int slot) {
        CompoundTag nbt = stack.getTag();
        if (nbt == null) nbt = new CompoundTag();

        HeavyRocketProjectile projectile = new HeavyRocketProjectile(
                RadarAddonMod.HEAVY_ROCKET_ENTITY.get(), level);

        Direction facing = getBlockState().getValue(RocketRackBlock.FACING);
        Vec3 launchPos = Vec3.atCenterOf(worldPosition)
                .add(Vec3.atLowerCornerOf(facing.getNormal()).scale(0.6));
        projectile.setPos(launchPos.x, launchPos.y, launchPos.z);

        Vec3 dir = Vec3.atLowerCornerOf(facing.getNormal());
        projectile.setDeltaMovement(dir.scale(2.5f));

        projectile.getPersistentData().merge(nbt.copy());
        if (!projectile.getPersistentData().contains("fuel")) {
            projectile.getPersistentData().putInt("fuel", 4);
        }
        if (!projectile.getPersistentData().contains("thrust")) {
            projectile.getPersistentData().putFloat("thrust", 0.8f);
        }
        if (!projectile.getPersistentData().contains("burn_rate")) {
            projectile.getPersistentData().putFloat("burn_rate", 8.0f);
        }
        if (!projectile.getPersistentData().contains("added_gravity")) {
            projectile.getPersistentData().putFloat("added_gravity", -0.03f);
        }

        RackVsLaunch.stampShipVelocityBeforeSpawn(projectile, level, worldPosition);
        level.addFreshEntity(projectile);
        handler.setStackInSlot(slot, ItemStack.EMPTY);
        setChanged();

        level.playSound(null, worldPosition, SoundEvents.GENERIC_EXPLODE,
                SoundSource.BLOCKS, 0.5f, 1.5f);
    }
}
