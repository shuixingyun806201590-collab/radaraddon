package field92probe.sight;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.client.director.DirectorClient;
import field92probe.V3;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=EntityRenderDispatcher.class,remap=false)
abstract class StageActors {
    // The new world's UUIDs differ. DirectorFragments supplies the captured assemblies including their individual poses.
    @Inject(method="m_114384_",at=@At("HEAD"),cancellable=true)
    private void v3$hideDuplicate(Entity e,double x,double y,double z,float yaw,float tick,PoseStack p,
                                  MultiBufferSource b,int light,CallbackInfo ci) {
        if(V3.replay && !V3.pickup && V3.hold && DirectorClient.mainExportView() && (e instanceof LivingEntity
                || e instanceof AbstractContraptionEntity || e instanceof Projectile))ci.cancel();
    }
}
