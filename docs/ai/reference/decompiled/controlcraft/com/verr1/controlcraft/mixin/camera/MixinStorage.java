/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.multiplayer.ClientChunkCache$Storage
 *  org.spongepowered.asm.mixin.Mixin
 */
package com.verr1.controlcraft.mixin.camera;

import net.minecraft.client.multiplayer.ClientChunkCache;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value={ClientChunkCache.Storage.class})
public class MixinStorage {
}

