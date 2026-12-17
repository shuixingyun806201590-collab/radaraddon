package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.world.LevelMetadataGzip;
import java.io.File;
import java.io.IOException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value=LevelStorageSource.LevelStorageAccess.class, remap=false)
abstract class MixinLevelMetadataGzip {
    @Redirect(method={"saveDataTag(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/storage/WorldData;Lnet/minecraft/nbt/CompoundTag;)V",
            "m_78290_(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/storage/WorldData;Lnet/minecraft/nbt/CompoundTag;)V"}, require=0, at=@At(value="INVOKE",
            target="Lnet/minecraft/nbt/NbtIo;writeCompressed(Lnet/minecraft/nbt/CompoundTag;Ljava/io/File;)V"))
    private void radaraddon$levelData(CompoundTag tag, File file) throws IOException {
        LevelMetadataGzip.write(tag, file);
    }

    @Redirect(method={"saveDataTag(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/storage/WorldData;Lnet/minecraft/nbt/CompoundTag;)V",
            "m_78290_(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/storage/WorldData;Lnet/minecraft/nbt/CompoundTag;)V"}, require=0, at=@At(value="INVOKE",
            target="Lnet/minecraft/nbt/NbtIo;m_128944_(Lnet/minecraft/nbt/CompoundTag;Ljava/io/File;)V"))
    private void radaraddon$levelDataSrg(CompoundTag tag, File file) throws IOException {
        LevelMetadataGzip.write(tag, file);
    }
}
