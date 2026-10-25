/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.ModifyVariable
 *  org.valkyrienskies.core.apigame.world.IPlayer
 *  org.valkyrienskies.core.impl.game.ships.ShipObjectServerWorld
 */
package com.verr1.controlcraft.mixin.ai;

import com.verr1.controlcraft.foundation.managers.ServerCameraManager;
import com.verr1.controlcraft.hooks.VsChunkWatcherHook;
import java.util.HashSet;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.valkyrienskies.core.apigame.world.IPlayer;
import org.valkyrienskies.core.impl.game.ships.ShipObjectServerWorld;

@Mixin(value={ShipObjectServerWorld.class})
public class MixinShipObjectServerWorld {
    @ModifyVariable(method={"setPlayers"}, at=@At(value="HEAD"), remap=false, argsOnly=true)
    public Set<? extends IPlayer> setPlayers(Set<? extends IPlayer> players) {
        Set<IPlayer> ps = ServerCameraManager.getAllWatchers();
        HashSet<IPlayer> playerSet = new HashSet<IPlayer>(players);
        playerSet.addAll(ps);
        VsChunkWatcherHook.addExtraWatchers(playerSet);
        return playerSet;
    }
}

