package com.yourname.radaraddon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.stream.Stream;

/** Snapshot each visibility transition separately. Tracking callbacks can change section membership. */
@Mixin(value = PersistentEntitySectionManager.class, priority = 1100)
public abstract class MixinPersistentEntitySectionManagerSnapshot<T extends EntityAccess> {
    // Optimized storage can inline the four transitions into the outer method.
    @WrapOperation(method = {
            "updateChunkStatus(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/entity/Visibility;)V",
            "lambda$updateChunkStatus$6(Lnet/minecraft/world/level/entity/Visibility;Lnet/minecraft/world/level/entity/EntitySection;)V"
    }, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/entity/EntitySection;getEntities()Ljava/util/stream/Stream;"),
            require = 4)
    private Stream<T> radaraddon$sectionEntities(EntitySection<T> section, Operation<Stream<T>> original) {
        return radaraddon$snapshot(original.call(section));
    }

    @Unique
    private static <E> Stream<E> radaraddon$snapshot(Stream<E> live) {
        var snapshot = live.toList();
        return snapshot.isEmpty() ? Stream.empty() : snapshot.stream();
    }
}
