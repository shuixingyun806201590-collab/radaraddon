/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.BlockHitResult
 *  net.minecraft.world.phys.Vec3
 *  net.shao.shaolib.api.LodRaycastAPI
 */
package com.verr1.controlcraft.content.compact.shaolib.impl;

import com.verr1.controlcraft.content.compact.shaolib.IShaoLibProxy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.shao.shaolib.api.LodRaycastAPI;

public class ShaoLibProxyImpl
implements IShaoLibProxy {
    @Override
    public BlockHitResult fastClip(ServerLevel level, Vec3 start, Vec3 end) {
        return LodRaycastAPI.clipActualOrCachedIncludeShips((Level)level, (Vec3)start, (Vec3)end, (boolean)true, (boolean)false, $ -> true);
    }
}

