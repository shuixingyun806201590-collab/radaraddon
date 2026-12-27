package field92probe.sight;

import field92probe.SingleParticles;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=ParticleEngine.class,remap=false)
abstract class SingleParticleClock {
    @Inject(method="m_107388_()V",at=@At("HEAD"),cancellable=true)
    private void film$hold(CallbackInfo ci) {
        if(SingleParticles.hold())ci.cancel();
    }

    // Forge's frustum-aware render overload is a Forge addition, without an SRG method name.
    @ModifyVariable(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;)V",
            at=@At("HEAD"),argsOnly=true,ordinal=0)
    private float film$partial(float client) { return SingleParticles.fraction(client); }

    @Inject(method="m_107370_",at=@At("RETURN"))
    private void film$smoke(ParticleOptions options,double x,double y,double z,double dx,double dy,double dz,
                            CallbackInfoReturnable<Particle> result) {
        SingleParticles.observe(options,result.getReturnValue(),x,y,z);
    }
}
