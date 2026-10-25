/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.content.gui.wand.mode;

import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractMultipleSelectionMode;
import com.verr1.controlcraft.foundation.api.IWandMode;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.network.packets.GenericServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.type.WandModesType;
import com.verr1.controlcraft.registry.ControlCraftPackets;

public class WandDestroyAllConstrainMode
extends WandAbstractMultipleSelectionMode {
    public static WandDestroyAllConstrainMode instance;

    public static void createInstance() {
        instance = new WandDestroyAllConstrainMode();
    }

    @Override
    public IWandMode getInstance() {
        return instance;
    }

    @Override
    public String getID() {
        return "destroy_all";
    }

    @Override
    public void onSelection(WandSelection selection) {
        GenericServerPacket p = new GenericServerPacket.builder(RegisteredPacketType.DESTROY_ALL_CONSTRAIN).withLong(selection.pos().m_121878_()).build();
        ControlCraftPackets.getChannel().sendToServer((Object)p);
    }

    @Override
    public String tickCallBackInfo() {
        return WandModesType.DESTROY.tickCallBackInfo(this.state).getString();
    }
}

