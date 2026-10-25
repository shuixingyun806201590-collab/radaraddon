/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.server.level.ChunkMap$TrackedEntity
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.phys.Vec3
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Redirect
 */
package com.verr1.controlcraft.mixin.camera;

import com.verr1.controlcraft.foundation.managers.ServerCameraManager;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value={ChunkMap.TrackedEntity.class})
public class MixinChunkMap$TrackedEntity {
    @Redirect(method={"updatePlayer"}, at=@At(value="INVOKE", target="Lnet/minecraft/server/level/ServerPlayer;position()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 wwa(ServerPlayer player) {
        if (ServerCameraManager.isRegistered(player.m_20148_())) {
            return ServerCameraManager.getCachedCameraOrPlayerPosition(player);
        }
        return player.m_20182_();
    }
}

