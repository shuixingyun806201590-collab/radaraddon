package com.yourname.radaraddon.mixin.polymorph;

import com.illusivesoulworks.polymorph.common.impl.PolymorphCommon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * {@code blockEntity2RecipeData} 是 LinkedList。并发改节点时 {@code ListItr.next}
 * 会 {@code this.next == null}。快照后再遍历。
 */
@Mixin(value = PolymorphCommon.class, remap = false)
public abstract class MixinPolymorphTryCreateRecipeData {

	@Redirect(
			method = {
					"tryCreateRecipeData(Lnet/minecraft/world/level/block/entity/BlockEntity;)Ljava/util/Optional;",
					"tryCreateRecipeData(Lnet/minecraft/world/item/ItemStack;)Ljava/util/Optional;"
			},
			at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;"),
			remap = false,
			require = 0
	)
	private Iterator<?> radaraddon$snapshotList(List<?> list) {
		if (list == null) {
			return Collections.emptyIterator();
		}
		try {
			Object[] arr = list.toArray();
			ArrayList<Object> copy = new ArrayList<>(arr.length);
			for (Object o : arr) {
				if (o != null) {
					copy.add(o);
				}
			}
			return copy.iterator();
		} catch (Throwable ignored) {
			return Collections.emptyIterator();
		}
	}
}
