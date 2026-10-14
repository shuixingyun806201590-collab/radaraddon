package com.yourname.radaraddon.eo;
import net.minecraft.nbt.CompoundTag;
public final class OpticalTargetCodec {
    private OpticalTargetCodec() {}
    public static CompoundTag write(OpticalTargetRef ref){return ref==null?new CompoundTag():ref.save();}
    public static OpticalTargetRef read(CompoundTag tag){return OpticalTargetRef.load(tag);}
}
