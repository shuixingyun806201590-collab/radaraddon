package com.yourname.radaraddon.mixin.dh;

import com.seibel.distanthorizons.core.dependencyInjection.SingletonInjector;
import com.seibel.distanthorizons.core.wrapperInterfaces.minecraft.IMinecraftClientWrapper;
import java.lang.reflect.Field;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.wrapperInterfaces.modAccessor.AbstractOptifineAccessor", remap = false)
abstract class MixinDhOptifinePresence {
    @Unique private static volatile Field radaraddon$presentFogField;
    @Unique private static volatile Class<?> radaraddon$absentFogType;

    @Shadow
    public static Field getOptifineFogField() {
        throw new AssertionError();
    }

    // optifinePresent consumes this result only as a boolean. Direct callers of
    // getOptifineFogField keep independent Field objects and their own access flags.
    @SuppressWarnings("removal")
    @Redirect(method = "optifinePresent", at = @At(value = "INVOKE", target =
            "Lcom/seibel/distanthorizons/core/wrapperInterfaces/modAccessor/AbstractOptifineAccessor;getOptifineFogField()Ljava/lang/reflect/Field;"))
    private static Field radaraddon$presenceField() {
        if (System.getSecurityManager() != null) return getOptifineFogField();
        Class<?> type = SingletonInjector.INSTANCE.get(IMinecraftClientWrapper.class).getOptionsObject().getClass();
        Field present = radaraddon$presentFogField;
        if (present != null && present.getDeclaringClass() == type) return present;
        if (type == radaraddon$absentFogType) return null;
        for (Field field : type.getDeclaredFields()) {
            if ("ofFogType".equals(field.getName())) {
                radaraddon$presentFogField = field;
                return field;
            }
        }
        radaraddon$absentFogType = type;
        return null;
    }
}
