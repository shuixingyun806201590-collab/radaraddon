/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  org.joml.Vector3d
 */
package com.verr1.controlcraft.foundation.data.logical;

import net.minecraft.core.BlockPos;
import org.joml.Vector3d;

public record LogicalFlap(BlockPos posInShip, Vector3d normal, double lift, double drag, boolean legacyAerodynamics) {
}
