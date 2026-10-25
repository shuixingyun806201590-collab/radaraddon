/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.verr1.controlcraft.content.valkyrienskies.attachments.ExpirableForceInducer
 *  com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper
 *  kotlin.jvm.functions.Function1
 *  org.jetbrains.annotations.NotNull
 *  org.valkyrienskies.core.api.ships.PhysShip
 *  org.valkyrienskies.core.api.ships.ServerShip
 */
package com.verr1.controlcraft.content.valkyrienskies.attachments;

import com.verr1.controlcraft.content.valkyrienskies.attachments.ExpirableForceInducer;
import com.verr1.controlcraft.content.valkyrienskies.controls.InducerControls;
import com.verr1.controlcraft.foundation.data.logical.LogicalJet;
import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import kotlin.jvm.functions.Function1;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;

public class JetForceInducer
extends ExpirableForceInducer<LogicalJet> {
    public static JetForceInducer getOrCreate(ServerShip ship) {
        JetForceInducer obj = (JetForceInducer)((Object)ship.getAttachment(JetForceInducer.class));
        if (obj == null) {
            obj = new JetForceInducer();
            ship.saveAttachment(JetForceInducer.class, (Object)obj);
        }
        return obj;
    }

    protected void consume(@NotNull PhysShip physShip, @NotNull Function1<? super Long, ? extends PhysShip> lookupPhysShip, @NotNull LogicalJet context) {
        InducerControls.jetTickControls(context, PhysShipWrapper.of((PhysShip)physShip));
    }
}
