package com.yourname.radaraddon.mixin.dh;

import com.seibel.distanthorizons.core.util.objects.quadTree.QuadNode;
import com.seibel.distanthorizons.core.util.objects.quadTree.QuadTree;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** DH 2.4.5b. Enumeration can outlive the root window that supplied the position.
 * The original iterator already advances past a missing node. Keep all other
 * reads, the bounds assertion itself, and all mutation paths strict. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.util.objects.quadTree.QuadTree$QuadTreeNodeIterator", remap = false)
abstract class MixinDhRootIterator {
    @Redirect(method = "getNextChildNodeIterator", require = 1, remap = false,
            at = @At(value = "INVOKE", target = "Lcom/seibel/distanthorizons/core/util/objects/quadTree/QuadTree;getNode(J)Lcom/seibel/distanthorizons/core/util/objects/quadTree/QuadNode;"))
    private QuadNode<?> radaraddon$currentRoot(QuadTree<?> tree, long pos) {
        if (!tree.isSectionPosInBounds(pos)) return null;
        try {
            return tree.getNode(pos);
        } catch (IndexOutOfBoundsException moved) {
            // The center can change between the optimistic test and DH's own test.
            String reason = moved.getMessage();
            if (reason != null && reason.startsWith("QuadTree GetOrSet failed. Position out of bounds, min pos:")
                    && !tree.isSectionPosInBounds(pos)) return null;
            throw moved;
        }
    }
}
