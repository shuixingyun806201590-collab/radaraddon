package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

public class AISmokeBlockEntity extends BlockEntity {
    private boolean powered = true;
    private int firstFireDelay = 60;
    private int cooldown = 0;
    private boolean hasFiredOnce = false;

    private static final int FIRST_FIRE_DELAY = 60;
    private static final int COOLDOWN_TOTAL = 3600;
    private static final double HORIZONTAL_SPEED = 0.5;
    private static final double VERTICAL_SPEED = 0.8;

    public AISmokeBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AI_SMOKE_ENTITY.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AISmokeBlockEntity entity) {
        if (level.isClientSide || !entity.powered) return;

        if (entity.cooldown > 0) {
            entity.cooldown--;
            return;
        }

        if (!entity.hasFiredOnce) {
            entity.firstFireDelay--;
            if (entity.firstFireDelay <= 0) {
                fireSmoke((ServerLevel) level, pos);
                entity.hasFiredOnce = true;
                entity.cooldown = COOLDOWN_TOTAL;
                entity.setChanged();
            }
            return;
        }

        fireSmoke((ServerLevel) level, pos);
        entity.cooldown = COOLDOWN_TOTAL;
        entity.setChanged();
    }

    private static void fireSmoke(ServerLevel level, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos).add(0, 1.0, 0);
        Vec3[] directions = {
                new Vec3(1, 0, 0), new Vec3(-1, 0, 0),
                new Vec3(0, 0, 1), new Vec3(0, 0, -1)
        };

        EntityType<?> smokeType = ForgeRegistries.ENTITY_TYPES.getValue(
                new ResourceLocation("radaraddon", "smokelauncherammogo"));
        if (smokeType == null) return;

        for (Vec3 dir : directions) {
            Entity e = smokeType.create(level);
            if (e == null) continue;
            e.setPos(center);
            Vec3 vel = dir.scale(HORIZONTAL_SPEED).add(0, VERTICAL_SPEED, 0);
            e.setDeltaMovement(vel);
            level.addFreshEntity(e);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("powered", powered);
        tag.putInt("first_fire_delay", firstFireDelay);
        tag.putInt("cooldown", cooldown);
        tag.putBoolean("has_fired", hasFiredOnce);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("powered")) this.powered = tag.getBoolean("powered");
        if (tag.contains("first_fire_delay")) this.firstFireDelay = tag.getInt("first_fire_delay");
        if (tag.contains("cooldown")) this.cooldown = tag.getInt("cooldown");
        if (tag.contains("has_fired")) this.hasFiredOnce = tag.getBoolean("has_fired");
    }
}