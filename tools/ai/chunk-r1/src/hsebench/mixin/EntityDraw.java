package hsebench.mixin;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityDraw {
    @Inject(method="m_114384_",at=@At("HEAD"),remap=false,require=1)
    private void witness(Entity entity,double x,double y,double z,float yaw,float partial,PoseStack poses,MultiBufferSource buffer,int light,CallbackInfo ci){hsebench.EntityWitness.rendered(entity);}
}
