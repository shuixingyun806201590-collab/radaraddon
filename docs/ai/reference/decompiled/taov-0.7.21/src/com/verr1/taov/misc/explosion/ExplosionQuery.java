package com.verr1.taov.misc.explosion;

import java.util.List;
import net.minecraft.world.phys.Vec3;

public interface ExplosionQuery {
   List<ExplosionQueryResult> get(Vec3 var1, int var2);
}
