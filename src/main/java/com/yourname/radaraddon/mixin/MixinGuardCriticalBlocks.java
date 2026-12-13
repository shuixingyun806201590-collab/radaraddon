package com.yourname.radaraddon.mixin;

import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observe actual critical-block replacement before native onRemove restores a turret to blocks. Unloading never calls this. */
@Mixin(LevelChunk.class)
public abstract class MixinGuardCriticalBlocks {
    @Unique private static Method radarGuard$change;
    @Unique private static boolean radarGuard$looked, radarGuard$warned;

    @Inject(method = {"setBlockState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",
            "m_6978_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;"}, at = @At("HEAD"), remap = false)
    private void radarGuard$beforeRemove(BlockPos pos, BlockState next, boolean moving, CallbackInfoReturnable<BlockState> cir) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        if (!(chunk.getLevel() instanceof ServerLevel level)) return;
        BlockState old = chunk.getBlockState(pos);
        if (old.getBlock() == next.getBlock() || !old.hasBlockEntity()) return;
        String id = BuiltInRegistries.BLOCK.getKey(old.getBlock()).toString();
        if (!"radaraddon:ground_ai_core".equals(id) && !"taov_core:ai_manager".equals(id)
                && !"taov_core:ai_schematic".equals(id) && !"vscontrolcraft:ai_manager".equals(id)
                && !"vscontrolcraft:ai_schematic".equals(id) && !"createbigcannons:cannon_mount".equals(id)) return;
        try {
            if (!radarGuard$looked) {
                radarGuard$looked = true;
                Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon")
                        .map(net.minecraftforge.fml.ModContainer::getMod).orElse(null);
                ClassLoader cl = mod == null ? Thread.currentThread().getContextClassLoader() : mod.getClass().getClassLoader();
                radarGuard$change = Class.forName("com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties", true, cl)
                        .getMethod("beforeBlockChange", Level.class, BlockPos.class, BlockState.class, BlockState.class);
            }
            if (radarGuard$change != null) radarGuard$change.invoke(null, level, pos, old, next);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            if (!radarGuard$warned) {
                radarGuard$warned = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").warn("Guard critical-block hook failed", error);
            }
        }
    }
}
