package com.yourname.radaraddon.quad;

import com.simibubi.create.content.contraptions.behaviour.MovementBehaviour;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;

/** Render the same four real inventories on a Create part and save their current contents. */
public final class QuadMoving implements MovementBehaviour {
    @Override public boolean renderAsNormalBlockEntity() { return true; }
    @Override public void writeExtraData(MovementContext context) {
        if(context.contraption!=null && context.contraption.presentBlockEntities.get(context.localPos) instanceof QuadFrameEntity frame)
            context.blockEntityData=frame.saveWithFullMetadata();
    }
}
