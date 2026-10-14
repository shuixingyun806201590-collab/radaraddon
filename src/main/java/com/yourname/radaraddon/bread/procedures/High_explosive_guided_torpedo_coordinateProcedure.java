/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.resources.ResourceLocation
 *  net.minecraft.sounds.SoundEvent
 *  net.minecraft.sounds.SoundSource
 *  net.minecraft.util.Mth
 *  net.minecraft.util.RandomSource
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.entity.LivingEntity
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.LevelAccessor
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.registries.ForgeRegistries
 */
package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

public class High_explosive_guided_torpedo_coordinateProcedure {
    public static void execute(LevelAccessor world, double x, double y, double z, Entity entity) {
        ItemStack itemStack;
        Player _player;
        Level _level;
        BlockState _bs;
        BlockEntity _blockEntity;
        BlockPos _bp;
        Level _level2;
        ItemStack itemStack2;
        LivingEntity _livEnt;
        if (entity == null) {
            return;
        }
        if (entity instanceof LivingEntity) {
            _livEnt = (LivingEntity)entity;
            itemStack2 = _livEnt.getMainHandItem();
        } else {
            itemStack2 = ItemStack.EMPTY;
        }
        if (itemStack2.getItem() == MianbaosModernwarfareModItems.COORDINATECHANGER.get()) {
            LivingEntity _livEnt2;
            LivingEntity _livEnt3;
            LivingEntity _livEnt4;
            if (world instanceof Level) {
                _level2 = (Level)world;
                if (!_level2.isClientSide()) {
                    _level2.playSound(null, BlockPos.containing((double)x, (double)y, (double)z), (SoundEvent)ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("entity.experience_orb.pickup")), SoundSource.NEUTRAL, 0.8f, 0.6f);
                } else {
                    _level2.playLocalSound(x, y, z, (SoundEvent)ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("entity.experience_orb.pickup")), SoundSource.NEUTRAL, 0.8f, 0.6f, false);
                }
            }
            if (!world.isClientSide()) {
                _bp = BlockPos.containing((double)x, (double)y, (double)z);
                _blockEntity = world.getBlockEntity(_bp);
                _bs = world.getBlockState(_bp);
                if (_blockEntity != null) {
                    _blockEntity.getPersistentData().putBoolean("\u5750\u6807\u6a21\u5f0f", true);
                    _blockEntity.setChanged();
                }
                if (world instanceof Level) {
                    _level = (Level)world;
                    _level.sendBlockUpdated(_bp, _bs, _bs, 3);
                }
            }
            if (!world.isClientSide()) {
                _bp = BlockPos.containing((double)x, (double)y, (double)z);
                _blockEntity = world.getBlockEntity(_bp);
                _bs = world.getBlockState(_bp);
                if (_blockEntity != null) {
                    ItemStack itemStack3;
                    ItemStack itemStack4;
                    ItemStack itemStack5;
                    CompoundTag compoundTag = _blockEntity.getPersistentData();
                    if (entity instanceof LivingEntity) {
                        _livEnt4 = (LivingEntity)entity;
                        itemStack5 = _livEnt4.getMainHandItem();
                    } else {
                        itemStack5 = ItemStack.EMPTY;
                    }
                    double d = itemStack5.getOrCreateTag().getDouble("x\u5750\u6807");
                    RandomSource randomSource = RandomSource.create();
                    if (entity instanceof LivingEntity) {
                        _livEnt3 = (LivingEntity)entity;
                        itemStack4 = _livEnt3.getMainHandItem();
                    } else {
                        itemStack4 = ItemStack.EMPTY;
                    }
                    int n = (int)(0.0 - itemStack4.getOrCreateTag().getDouble("offsetsX"));
                    if (entity instanceof LivingEntity) {
                        _livEnt2 = (LivingEntity)entity;
                        itemStack3 = _livEnt2.getMainHandItem();
                    } else {
                        itemStack3 = ItemStack.EMPTY;
                    }
                    compoundTag.putDouble("target_x", d + (double)Mth.nextInt((RandomSource)randomSource, (int)n, (int)((int)itemStack3.getOrCreateTag().getDouble("offsetsX"))));
                }
                if (world instanceof Level) {
                    _level = (Level)world;
                    _level.sendBlockUpdated(_bp, _bs, _bs, 3);
                }
            }
            if (!world.isClientSide()) {
                _bp = BlockPos.containing((double)x, (double)y, (double)z);
                _blockEntity = world.getBlockEntity(_bp);
                _bs = world.getBlockState(_bp);
                if (_blockEntity != null) {
                    ItemStack itemStack6;
                    ItemStack itemStack7;
                    ItemStack itemStack8;
                    CompoundTag compoundTag = _blockEntity.getPersistentData();
                    if (entity instanceof LivingEntity) {
                        _livEnt4 = (LivingEntity)entity;
                        itemStack8 = _livEnt4.getMainHandItem();
                    } else {
                        itemStack8 = ItemStack.EMPTY;
                    }
                    double d = itemStack8.getOrCreateTag().getDouble("y\u5750\u6807");
                    RandomSource randomSource = RandomSource.create();
                    if (entity instanceof LivingEntity) {
                        _livEnt3 = (LivingEntity)entity;
                        itemStack7 = _livEnt3.getMainHandItem();
                    } else {
                        itemStack7 = ItemStack.EMPTY;
                    }
                    int n = (int)(0.0 - itemStack7.getOrCreateTag().getDouble("offsetsY"));
                    if (entity instanceof LivingEntity) {
                        _livEnt2 = (LivingEntity)entity;
                        itemStack6 = _livEnt2.getMainHandItem();
                    } else {
                        itemStack6 = ItemStack.EMPTY;
                    }
                    compoundTag.putDouble("target_y", d + (double)Mth.nextInt((RandomSource)randomSource, (int)n, (int)((int)itemStack6.getOrCreateTag().getDouble("offsetsY"))));
                }
                if (world instanceof Level) {
                    _level = (Level)world;
                    _level.sendBlockUpdated(_bp, _bs, _bs, 3);
                }
            }
            if (!world.isClientSide()) {
                _bp = BlockPos.containing((double)x, (double)y, (double)z);
                _blockEntity = world.getBlockEntity(_bp);
                _bs = world.getBlockState(_bp);
                if (_blockEntity != null) {
                    ItemStack itemStack9;
                    ItemStack itemStack10;
                    ItemStack itemStack11;
                    CompoundTag compoundTag = _blockEntity.getPersistentData();
                    if (entity instanceof LivingEntity) {
                        _livEnt4 = (LivingEntity)entity;
                        itemStack11 = _livEnt4.getMainHandItem();
                    } else {
                        itemStack11 = ItemStack.EMPTY;
                    }
                    double d = itemStack11.getOrCreateTag().getDouble("z\u5750\u6807");
                    RandomSource randomSource = RandomSource.create();
                    if (entity instanceof LivingEntity) {
                        _livEnt3 = (LivingEntity)entity;
                        itemStack10 = _livEnt3.getMainHandItem();
                    } else {
                        itemStack10 = ItemStack.EMPTY;
                    }
                    int n = (int)(0.0 - itemStack10.getOrCreateTag().getDouble("offsetsX"));
                    if (entity instanceof LivingEntity) {
                        _livEnt2 = (LivingEntity)entity;
                        itemStack9 = _livEnt2.getMainHandItem();
                    } else {
                        itemStack9 = ItemStack.EMPTY;
                    }
                    compoundTag.putDouble("target_z", d + (double)Mth.nextInt((RandomSource)randomSource, (int)n, (int)((int)itemStack9.getOrCreateTag().getDouble("offsetsX"))));
                }
                if (world instanceof Level) {
                    _level = (Level)world;
                    _level.sendBlockUpdated(_bp, _bs, _bs, 3);
                }
            }
            if (entity instanceof Player && !(_player = (Player)entity).level().isClientSide()) {
                _player.displayClientMessage((Component)Component.literal((String)("\u6253\u51fb\u5750\u6807/COORDINATE :X:" + BlockPersistentNbt.getDouble(world, BlockPos.containing((double)x, (double)y, (double)z), "target_x") + " Y:" + BlockPersistentNbt.getDouble(world, BlockPos.containing((double)x, (double)y, (double)z), "target_y") + " Z:" + BlockPersistentNbt.getDouble(world, BlockPos.containing((double)x, (double)y, (double)z), "target_z"))), true);
            }
        }
        if (entity instanceof LivingEntity) {
            _livEnt = (LivingEntity)entity;
            itemStack = _livEnt.getMainHandItem();
        } else {
            itemStack = ItemStack.EMPTY;
        }
        if (itemStack.getItem() == Items.AIR) {
            if (world instanceof Level) {
                _level2 = (Level)world;
                if (!_level2.isClientSide()) {
                    _level2.playSound(null, BlockPos.containing((double)x, (double)y, (double)z), (SoundEvent)ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("entity.experience_orb.pickup")), SoundSource.NEUTRAL, 0.8f, 0.6f);
                } else {
                    _level2.playLocalSound(x, y, z, (SoundEvent)ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("entity.experience_orb.pickup")), SoundSource.NEUTRAL, 0.8f, 0.6f, false);
                }
            }
            if (!world.isClientSide()) {
                _bp = BlockPos.containing((double)x, (double)y, (double)z);
                _blockEntity = world.getBlockEntity(_bp);
                _bs = world.getBlockState(_bp);
                if (_blockEntity != null) {
                    _blockEntity.getPersistentData().putBoolean("\u5750\u6807\u6a21\u5f0f", false);
                    _blockEntity.setChanged();
                }
                if (world instanceof Level) {
                    _level = (Level)world;
                    _level.sendBlockUpdated(_bp, _bs, _bs, 3);
                }
            }
            if (!world.isClientSide()) {
                _bp = BlockPos.containing((double)x, (double)y, (double)z);
                _blockEntity = world.getBlockEntity(_bp);
                _bs = world.getBlockState(_bp);
                if (_blockEntity != null) {
                    _blockEntity.getPersistentData().putString("\u9891\u9053", "");
                    _blockEntity.setChanged();
                }
                if (world instanceof Level) {
                    _level = (Level)world;
                    _level.sendBlockUpdated(_bp, _bs, _bs, 3);
                }
            }
            if (!world.isClientSide()) {
                _bp = BlockPos.containing((double)x, (double)y, (double)z);
                _blockEntity = world.getBlockEntity(_bp);
                _bs = world.getBlockState(_bp);
                if (_blockEntity != null) {
                    _blockEntity.getPersistentData().putDouble("target_x", 0.0);
                    _blockEntity.setChanged();
                }
                if (world instanceof Level) {
                    _level = (Level)world;
                    _level.sendBlockUpdated(_bp, _bs, _bs, 3);
                }
            }
            if (!world.isClientSide()) {
                _bp = BlockPos.containing((double)x, (double)y, (double)z);
                _blockEntity = world.getBlockEntity(_bp);
                _bs = world.getBlockState(_bp);
                if (_blockEntity != null) {
                    _blockEntity.getPersistentData().putDouble("target_y", 0.0);
                    _blockEntity.setChanged();
                }
                if (world instanceof Level) {
                    _level = (Level)world;
                    _level.sendBlockUpdated(_bp, _bs, _bs, 3);
                }
            }
            if (!world.isClientSide()) {
                _bp = BlockPos.containing((double)x, (double)y, (double)z);
                _blockEntity = world.getBlockEntity(_bp);
                _bs = world.getBlockState(_bp);
                if (_blockEntity != null) {
                    _blockEntity.getPersistentData().putDouble("target_z", 0.0);
                    _blockEntity.setChanged();
                }
                if (world instanceof Level) {
                    _level = (Level)world;
                    _level.sendBlockUpdated(_bp, _bs, _bs, 3);
                }
            }
            if (entity instanceof Player && !(_player = (Player)entity).level().isClientSide()) {
                _player.displayClientMessage((Component)Component.literal((String)"\u6a21\u5f0f\u5f52\u96f6"), true);
            }
        }
    }
}

