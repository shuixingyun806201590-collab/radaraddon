package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import net.minecraft.core.BlockPos;

/** 弹药库弹道命中。必须独立顶层类，禁止 {@code MagazineHitIndex$Hit}。 */
public record MagazineHit(MagazineBlockEntity controller, BlockPos approxPos, double t) {}
