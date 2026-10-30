package com.yourname.radaraddon.mixin.embeddium;

import com.yourname.radaraddon.client.embeddium.ShipChunkProbe;
import com.yourname.radaraddon.client.embeddium.ShipRebuildOrder;
import me.jellysquid.mods.sodium.client.render.chunk.ChunkUpdateType;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager;
import me.jellysquid.mods.sodium.client.render.viewport.Viewport;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Map;

/**
 * VSR-1: VS 2.3.0-beta.10..12 merge ship rebuild lists at the tail of Embeddium's queues, so new ship sections
 * starve behind world work (VS #976, fixed upstream in 2.4.0). Priority 2000 so this TAIL callback runs after VS's
 * own TAIL merge; the plugin skips it when VS already sorts by distance. Sodium types stay in this file.
 */
@Mixin(value = RenderSectionManager.class, remap = false, priority = 2000)
public abstract class MixinEmbeddiumShipRebuildOrder {

    @Shadow
    private Map<ChunkUpdateType, ArrayDeque<RenderSection>> rebuildLists;

    @Shadow
    @Final
    private ClientLevel world;

    @Inject(method = "createTerrainRenderList", at = @At("TAIL"), remap = false, require = 0)
    private void radaraddon$shipSectionsFirst(Camera camera, Viewport viewport, int frame, boolean spectator,
                                              CallbackInfo ci) {
        ClientLevel level = this.world;
        ShipRebuildOrder.apply(this.rebuildLists,
                section -> ShipChunkProbe.isShipRelatedChunk(level, section.getChunkX(), section.getChunkZ()));
    }
}
