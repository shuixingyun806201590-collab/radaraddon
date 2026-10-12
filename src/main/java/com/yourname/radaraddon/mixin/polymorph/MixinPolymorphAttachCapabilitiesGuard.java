package com.yourname.radaraddon.mixin.polymorph;

import com.illusivesoulworks.polymorph.common.CommonEventsListener;
import com.illusivesoulworks.polymorph.api.common.base.IPolymorphCommon;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 0.49.3 真实调用是 {@code IPolymorphCommon.tryCreateRecipeData(BlockEntity)}，
 * 不是带 AttachCapabilitiesEvent 的方法。异常必须在这里吞掉。
 */
@Mixin(value = CommonEventsListener.class, remap = false)
public abstract class MixinPolymorphAttachCapabilitiesGuard {

	@Unique
	private static final AtomicInteger radaraddon$fails = new AtomicInteger();

	@Redirect(
			method = "attachCapabilities",
			at = @At(
					value = "INVOKE",
					target = "Lcom/illusivesoulworks/polymorph/api/common/base/IPolymorphCommon;tryCreateRecipeData(Lnet/minecraft/world/level/block/entity/BlockEntity;)Ljava/util/Optional;"
			),
			remap = false,
			require = 0
	)
	private Optional<?> radaraddon$safeTry(IPolymorphCommon common, BlockEntity be) {
		try {
			return common.tryCreateRecipeData(be);
		} catch (Throwable t) {
			int n = radaraddon$fails.incrementAndGet();
			if (n <= 8 || (n & 1023) == 0) {
				Throwable c = t.getCause() != null ? t.getCause() : t;
				System.err.println("[radaraddon] polymorph tryCreateRecipeData n=" + n + " " + c);
			}
			return Optional.empty();
		}
	}
}
