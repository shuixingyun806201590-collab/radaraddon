package com.yourname.radaraddon.client.observer;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;

/** The Fabulous item layer requires an in-world target; history uses the caller's GUI target. */
final class ReplayMeshesRenderTypes {
    static RenderType standalone(RenderType type) {
        return type==Sheets.translucentItemSheet()?Sheets.translucentCullBlockSheet():type;
    }
}
