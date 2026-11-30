package com.yourname.radaraddon.mixin.create;

import com.jozufozu.flywheel.light.GPULightVolume;
import com.jozufozu.flywheel.util.box.ImmutableBox;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.render.ContraptionLighter;
import com.simibubi.create.content.contraptions.render.ContraptionProgram;
import com.simibubi.create.content.contraptions.render.ContraptionRenderInfo;
import com.simibubi.create.content.contraptions.render.EmptyLighter;
import com.simibubi.create.content.contraptions.render.FlwContraption;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import java.nio.FloatBuffer;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL20;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

/** Create's volume stores shipyard light. A parent ship's motion has no part in its texture coordinates. */
@Mixin(value = FlwContraption.class, remap = false)
public abstract class MixinFlwShipLightCoordinates {
    @Shadow @Final private ContraptionLighter<?> lighter;
    @Unique private final Matrix4f radaraddon$lightMatrix = new Matrix4f();
    @Unique private boolean radaraddon$shipLight;
    // Programs are replaced on resource reload. Only the render thread binds them.
    @Unique private static final Map<ContraptionProgram, int[]> radaraddon$uniforms = new WeakHashMap<>();
    @Unique private static final FloatBuffer radaraddon$matrixBuffer = BufferUtils.createFloatBuffer(16);

    @Inject(method = "setupMatrices", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lcom/simibubi/create/content/contraptions/render/FlwContraption;setupModelViewPartial(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/simibubi/create/content/contraptions/AbstractContraptionEntity;DDDF)V"), require = 0)
    private void radaraddon$prepareShipLight(PoseStack stack, double cameraX, double cameraY, double cameraZ,
                                             CallbackInfo ci) {
        radaraddon$shipLight = false;
        ContraptionRenderInfo info = (ContraptionRenderInfo) (Object) this;
        Contraption structure = info.contraption;
        AbstractContraptionEntity entity = structure.entity;
        if (entity == null || lighter instanceof EmptyLighter
                || !(VSGameUtilsKt.getShipManaging(entity) instanceof ClientShip)) return;
        GPULightVolume texture = lighter.lightVolume;
        if (texture.sizeX() <= 0 || texture.sizeY() <= 0 || texture.sizeZ() <= 0) return;
        float partial = AnimationTickHolder.getPartialTicks();
        radaraddon$shipLightMatrix(radaraddon$lightMatrix, info.getMatrices().getModel().last().pose(),
                Mth.lerp(partial, entity.xOld, entity.getX()), Mth.lerp(partial, entity.yOld, entity.getY()),
                Mth.lerp(partial, entity.zOld, entity.getZ()), texture);
        radaraddon$shipLight = true;
    }

    @Unique
    private static void radaraddon$shipLightMatrix(Matrix4f out, Matrix4f pose, double x, double y, double z,
                                                  ImmutableBox volume) {
        // Subtract in double before converting: adjacent blocks otherwise coincide at shipyard coordinates.
        out.scaling(1f / volume.sizeX(), 1f / volume.sizeY(), 1f / volume.sizeZ())
                .translate((float) (x - volume.getMinX()), (float) (y - volume.getMinY()),
                        (float) (z - volume.getMinZ())).mul(pose);
    }

    @Inject(method = "setup", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lcom/simibubi/create/content/contraptions/render/ContraptionProgram;bind(Lorg/joml/Matrix4f;Lnet/minecraft/world/phys/AABB;)V"), require = 0)
    private void radaraddon$bindShipLight(ContraptionProgram program, CallbackInfo ci) {
        if (!radaraddon$shipLight) return;
        int[] locations = radaraddon$uniforms.get(program);
        if (locations == null) {
            locations = new int[]{GL20.glGetUniformLocation(program.handle(), "uRadarShipLight"),
                    GL20.glGetUniformLocation(program.handle(), "uLightBoxSize")};
            radaraddon$uniforms.put(program, locations);
        }
        if (locations[0] < 0 || locations[1] < 0) return;
        GL20.glUniformMatrix4fv(locations[0], false, radaraddon$lightMatrix.get(radaraddon$matrixBuffer));
        // Create uploads positive dimensions on every bind, including the next draw on ordinary terrain.
        GL20.glUniform3f(locations[1], -1f, 1f, 1f);
    }
}
