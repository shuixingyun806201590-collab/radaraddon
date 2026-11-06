package com.yourname.radaraddon.cannon.lance;

import java.lang.ref.WeakReference;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** 过载中的光矛：过载时被拆炮/打掉（实体被销毁而不是区块卸载）也照样在最后位置自爆。顶层类。 */
final class LanceOverloadWatch {
    final WeakReference<Entity> entity;
    final ResourceKey<Level> dimension;
    Vec3 lastWorldPos;
    final int radiators;

    LanceOverloadWatch(Entity entity, ResourceKey<Level> dimension, Vec3 lastWorldPos, int radiators) {
        this.entity = new WeakReference<>(entity);
        this.dimension = dimension;
        this.lastWorldPos = lastWorldPos;
        this.radiators = radiators;
    }
}
