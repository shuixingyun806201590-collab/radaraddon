package com.yourname.radaraddon.quad.client;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.quad.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

public final class QuadClientSync {
    private QuadClientSync() {}
    public static void receive(QuadSyncPacket packet) {
        var level=Minecraft.getInstance().level;
        if(level==null || packet.data()==null || !(level.getEntity(packet.entity()) instanceof AbstractContraptionEntity entity)
            || !entity.getUUID().equals(packet.identity()) || entity.getContraption()==null) return;
        var c=entity.getContraption();var info=c.getBlocks().get(packet.local());
        if(info==null || !(info.state().getBlock() instanceof QuadFrameBlock)
            || !(c.presentBlockEntities.get(packet.local()) instanceof QuadFrameEntity frame)) return;
        frame.load(packet.data());frame.setBlockState(info.state());
        c.getBlocks().put(packet.local(),new StructureBlockInfo(packet.local(),info.state(),packet.data().copy()));
    }
}
