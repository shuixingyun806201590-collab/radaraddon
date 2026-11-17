package com.yourname.radaraddon.cannon.giant;

import com.simibubi.create.content.contraptions.ContraptionType;
import net.minecraft.resources.ResourceLocation;

/** ROT-2b P2: the contraption type of a giant rotary cannon on a CBC mount (new id). Top-level class. */
public final class GiantContraptionTypes {
    public static final ContraptionType MOUNTED_GIANT = ContraptionType.register(
            new ResourceLocation("radaraddon", "mounted_giant_rotary_cannon").toString(), MountedGiantContraption::new);

    private GiantContraptionTypes() {}

    /** Forces class init so the type is registered before worlds load. */
    public static void prepare() {
    }
}
