package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.lang.reflect.Method;
import java.util.Queue;
import java.util.Set;

/** No radaraddon class constants in Create's transformed classloader. */
@Mixin(value=Contraption.class,remap=false)
public abstract class MixinContraptionCampaign {
    @Unique private static Method campaign$locked;
    @Inject(method="moveBlock",at=@At("HEAD"),cancellable=true,remap=false)
    private void campaign$denyCapture(Level level,Direction direction,Queue<BlockPos> frontier,
                                     Set<BlockPos> visited,CallbackInfoReturnable<Boolean> result){
        if(level.isClientSide||frontier.peek()==null)return;
        try{
            if(campaign$locked==null){
                Object mod=net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon")
                        .map(net.minecraftforge.fml.ModContainer::getMod).orElse(null);
                if(mod==null)return;
                Class<?> bridge=Class.forName("com.yourname.radaraddon.campaign.CampaignProtection",true,mod.getClass().getClassLoader());
                campaign$locked=bridge.getMethod("locked",Level.class,BlockPos.class);
            }
            if(Boolean.TRUE.equals(campaign$locked.invoke(null,level,frontier.peek())))result.setReturnValue(false);
        }catch(ReflectiveOperationException failure){
            throw new IllegalStateException("Campaign equipment capture guard unavailable",failure);
        }
    }
}
