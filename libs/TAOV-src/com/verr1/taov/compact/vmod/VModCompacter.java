package com.verr1.taov.compact.vmod;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.joml.Vector3dc;

public interface VModCompacter {
   boolean place(String var1, ServerPlayer var2, ServerLevel var3, Vector3dc var4);
}
