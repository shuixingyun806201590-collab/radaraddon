package field92probe.sight;

import java.util.Locale;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** This release appends LOW/MEDIUM/HIGH to a dynamic texture key. Only fix the path sent to Minecraft. */
@Mixin(targets="com.yourname.radaraddon.client.display.DisplayTexturePool$Entry",remap=false)
abstract class DisplayPath {
    @ModifyArg(method="<init>(Ljava/lang/String;I)V",at=@At(value="INVOKE",
            target="Lnet/minecraft/resources/ResourceLocation;<init>(Ljava/lang/String;Ljava/lang/String;)V"),index=1)
    private String v3$texturePath(String path) {
        return path.startsWith("dynamic/sensor_display/") ? path.toLowerCase(Locale.ROOT) : path;
    }
}
