/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.gen.Accessor
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 *  org.valkyrienskies.core.impl.game.ships.ShipObjectServerWorld
 */
package com.verr1.controlcraft.mixin.accessor;

import java.util.Map;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.impl.game.ships.ShipObjectServerWorld;

@Mixin(value={ShipObjectServerWorld.class})
public interface ShipObjectServerWorldAccessor {
    @Accessor(value="constraints", remap=false)
    public Map<Integer, VSConstraint> controlCraft$getConstraints();

    @Accessor(value="shipIdToConstraints", remap=false)
    public Map<Long, Set<Integer>> controlCraft$getShipIdToConstraints();
}

