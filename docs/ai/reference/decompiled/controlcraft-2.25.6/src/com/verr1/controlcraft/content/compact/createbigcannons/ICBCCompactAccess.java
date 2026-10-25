package com.verr1.controlcraft.content.compact.createbigcannons;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.Level.ExplosionInteraction;
import net.minecraft.world.level.block.state.BlockState;

public interface ICBCCompactAccess {
   IPeripheral getComputercraft(ServerLevel var1, BlockPos var2);

   NamedComponent getCimulink(ServerLevel var1, BlockPos var2);

   BlockState cannonMountBlock(int var1);

   APAutocannonAccess createAutocannonAp(Level var1);

   Projectile createHEShell(Level var1);

   Explosion createExplosion(Level var1, double var2, double var4, double var6, double var8, boolean var10, ExplosionInteraction var11);
}
