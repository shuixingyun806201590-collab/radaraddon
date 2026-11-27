package com.yourname.radaraddon.weaponecho;

import net.minecraft.world.level.Explosion;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import java.lang.reflect.Field;

/** Read-only Mojmap/SRG field lookup. Does not touch explosion processing. */
final class ExplosionEchoFields {
    final Field radius = ObfuscationReflectionHelper.findField(Explosion.class, "f_46017_");
}
