package com.yourname.radaraddon.mixin.create;

import com.jozufozu.flywheel.core.source.ShaderSources;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Keep Create's light volume in ship coordinates while its vertices are drawn in camera space. */
@Pseudo
@Mixin(targets = "com.jozufozu.flywheel.core.source.ShaderSources", remap = false)
abstract class MixinFlywheelContraptionLightShader {

    @ModifyArg(method = "lambda$new$1", at = @At(value = "INVOKE",
            target = "Lcom/jozufozu/flywheel/core/source/SourceFile;<init>(Lcom/jozufozu/flywheel/core/source/ShaderSources;Lnet/minecraft/resources/ResourceLocation;Ljava/lang/String;)V"),
            index = 2, require = 0)
    private String radaraddon$orientLightVolume(ShaderSources sources, ResourceLocation name, String source) {
        if (!"create".equals(name.getNamespace()) || !"context/contraption.glsl".equals(name.getPath())) return source;

        // Amend the selected pack's source on each reload. An unfamiliar shader keeps its own lighting.
        String model = "uniform mat4 uModel;";
        String box = "BoxCoord = (worldPos.xyz - uLightBoxMin) / uLightBoxSize;";
        int modelAt = source.indexOf(model);
        int boxAt = source.indexOf(box);
        if (modelAt < 0 || boxAt < 0 || source.contains("uRadarShipLight")
                || source.lastIndexOf(model) != modelAt || source.lastIndexOf(box) != boxAt) return source;

        return source.replace(model, model + "\nuniform mat4 uRadarShipLight;")
                .replace(box, "BoxCoord = uLightBoxSize.x < 0.0 ? (uRadarShipLight * vec4(v.pos, 1.)).xyz"
                        + " : (worldPos.xyz - uLightBoxMin) / uLightBoxSize;");
    }
}
