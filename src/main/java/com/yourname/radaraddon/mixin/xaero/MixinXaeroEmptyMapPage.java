package com.yourname.radaraddon.mixin.xaero;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "xaero.map.misc.ConsistentBitArray", remap = false)
abstract class MixinXaeroEmptyMapPage {
    // Xaero packs four 13-bit entries per long, with unused high bits.
    @Unique private static final long[] radaraddon$emptyPage = new long[4096 / (64 / 13)];
    @Unique private static final VarHandle radaraddon$mapData = radaraddon$findMapData();

    @Unique
    private static VarHandle radaraddon$findMapData() {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        try {
            return lookup.findVarHandle(lookup.lookupClass(), "data", long[].class);
        } catch (NoSuchFieldException | IllegalAccessException ignored) {
            return null;
        }
    }

    @ModifyArg(method = "<init>(II)V", at = @At(value = "INVOKE",
            target = "Lxaero/map/misc/ConsistentBitArray;<init>(II[J)V"), index = 2, require = 1, allow = 1)
    private static long[] radaraddon$emptyMapPage(int bits, int entries, long[] supplied) {
        return supplied == null && bits == 13 && entries == 4096 && radaraddon$mapData != null
                ? radaraddon$emptyPage : supplied;
    }

    // The first data read in set() only loads a long. Keep its original bounds/null
    // exceptions and allocate storage only when Xaero is actually about to write.
    @ModifyExpressionValue(method = "set(II)V", at = @At(value = "FIELD",
            target = "Lxaero/map/misc/ConsistentBitArray;data:[J", opcode = Opcodes.GETFIELD, ordinal = 1),
            require = 1, allow = 1)
    private long[] radaraddon$mapPageToWrite(long[] observed) {
        return radaraddon$ownWritablePage(observed);
    }

    @ModifyExpressionValue(method = "getData()[J", at = @At(value = "FIELD",
            target = "Lxaero/map/misc/ConsistentBitArray;data:[J", opcode = Opcodes.GETFIELD),
            require = 1, allow = 1)
    private long[] radaraddon$exposeMapPage(long[] observed) {
        return radaraddon$ownWritablePage(observed);
    }

    @Unique
    private long[] radaraddon$ownWritablePage(long[] observed) {
        if (observed != radaraddon$emptyPage) return observed;
        long[] owned = new long[radaraddon$emptyPage.length];
        long[] previous = (long[]) radaraddon$mapData.compareAndExchange((Object) this, observed, owned);
        return previous == observed ? owned : previous;
    }
}
