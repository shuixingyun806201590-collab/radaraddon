package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.vehicle.ladder.LadderPartIndex;
import com.yourname.radaraddon.vehicle.ladder.LadderPartLevel;
import com.yourname.radaraddon.vehicle.ladder.LadderPartStore;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.function.Predicate;

/**
 * BL-4: every Level carries its boarding ladders' part index, and both getEntities overloads add the parts of the ladders whose
 * overall box meets the query, after Forge's own part loop (Forge 1.20.1-47.2.0 Level.java.patch: that loop walks
 * getPartEntities() whole, which no longer holds ladder parts). Logic in {@link LadderPartIndex}.
 * SRG names from MCPConfig 1.20.1-20230612.114412: getEntities(Entity,AABB,Predicate) m_6249_,
 * getEntities(EntityTypeTest,AABB,Predicate,List,int) m_260826_. require = 1: without these the ladder could not be stood on.
 * Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(Level.class)
public abstract class MixinLevelLadderParts implements LadderPartLevel {

    @Unique
    private final LadderPartStore radaraddon$ladders = new LadderPartStore();

    @Override
    public LadderPartStore radaraddon$ladderParts() {
        return radaraddon$ladders;
    }

    @Inject(
            method = {
                    "getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;",
                    "m_6249_(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"
            },
            at = @At("RETURN"),
            remap = false,
            require = 1
    )
    private void radaraddon$ladderParts(Entity except, AABB box, Predicate<? super Entity> predicate, CallbackInfoReturnable<List<Entity>> cir) {
        LadderPartIndex.collect((Level) (Object) this, except, box, predicate, cir.getReturnValue());
    }

    @Inject(
            method = {
                    "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;I)V",
                    "m_260826_(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;I)V"
            },
            at = @At("TAIL"),
            remap = false,
            require = 1
    )
    private <T extends Entity> void radaraddon$ladderPartsTyped(EntityTypeTest<Entity, T> test, AABB box, Predicate<? super T> predicate,
                                                                List<? super T> out, int limit, CallbackInfo ci) {
        LadderPartIndex.collectTyped((Level) (Object) this, test, box, predicate, out, limit);
    }
}
