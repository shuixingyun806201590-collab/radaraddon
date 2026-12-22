package com.yourname.radaraddon.mixin.perf;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraftforge.registries.ForgeRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Forge 47 inserts boxed IDs into a fresh Object2IntRBTreeMap at each snapshot.
 * Its bridge probes containsKey before inserting, traversing the same tree twice.
 * Use the primitive insertion and distinguish an absent key from a previous ID
 * equal to defaultReturnValue by the change in cardinality. Keep Forge's own
 * comparator, fresh snapshot, aliases, overrides, blocked IDs and write path.
 */
@Mixin(value = ForgeRegistry.class, remap = false)
abstract class MixinForgeSnapshotIds {
    @Redirect(method = "lambda$makeSnapshot$13(Lnet/minecraftforge/registries/ForgeRegistry$Snapshot;Ljava/lang/Integer;Ljava/lang/Object;)V",
            at = @At(value = "INVOKE",
                    target = "Lit/unimi/dsi/fastutil/objects/Object2IntMap;put(Ljava/lang/Object;Ljava/lang/Integer;)Ljava/lang/Integer;"),
            require = 0, remap = false)
    private Integer radaraddon$putSnapshotId(Object2IntMap<Object> ids, Object key, Integer id) {
        int before = ids.size();
        int old = ids.put(key, id.intValue());
        return ids.size() == before ? Integer.valueOf(old) : null;
    }
}
