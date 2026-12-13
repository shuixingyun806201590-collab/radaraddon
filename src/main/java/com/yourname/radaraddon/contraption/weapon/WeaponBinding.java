package com.yourname.radaraddon.contraption.weapon;

import java.lang.ref.WeakReference;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.core.BlockPos;

/** Weak value: neither the entity, its level, nor the block entity is retained by the index. */
public record WeaponBinding(WeakReference<AbstractContraptionEntity> entity, BlockPos local, boolean device) {}

