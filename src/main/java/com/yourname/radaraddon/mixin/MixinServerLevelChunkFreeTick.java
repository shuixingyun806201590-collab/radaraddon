package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.ChunkFreeWeapons;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only the per-entity tick lambda, not the general chunk ticket tracker. */
@Mixin(ServerLevel.class)
public abstract class MixinServerLevelChunkFreeTick {
    @Redirect(method = {"m_184063_(Lnet/minecraft/world/entity/Entity;)V", "lambda$tick$0(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$1(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$2(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$3(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$4(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$5(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$6(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$7(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$8(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$9(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$10(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$11(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$12(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$13(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$14(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$15(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$16(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$17(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$18(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$19(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$20(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$21(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$22(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$23(Lnet/minecraft/world/entity/Entity;)V"},
        at = @At(value="INVOKE", target="Lnet/minecraft/server/level/DistanceManager;m_183913_(J)Z"),
        remap=false, require=0)
    private boolean radaraddon$chunkFreeRangeSrg(DistanceManager manager, long chunk, Entity entity) {
        return ChunkFreeWeapons.active(entity) || manager.inEntityTickingRange(chunk);
    }
    @Redirect(method = {"m_184063_(Lnet/minecraft/world/entity/Entity;)V", "lambda$tick$0(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$1(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$2(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$3(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$4(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$5(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$6(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$7(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$8(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$9(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$10(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$11(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$12(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$13(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$14(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$15(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$16(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$17(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$18(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$19(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$20(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$21(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$22(Lnet/minecraft/world/entity/Entity;)V",
                  "lambda$tick$23(Lnet/minecraft/world/entity/Entity;)V"},
        at = @At(value="INVOKE", target="Lnet/minecraft/server/level/DistanceManager;inEntityTickingRange(J)Z"),
        remap=false, require=0)
    private boolean radaraddon$chunkFreeRangeMoj(DistanceManager manager, long chunk, Entity entity) {
        return ChunkFreeWeapons.active(entity) || manager.inEntityTickingRange(chunk);
    }
}
