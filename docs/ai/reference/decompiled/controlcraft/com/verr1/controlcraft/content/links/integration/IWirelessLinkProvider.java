/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 */
package com.verr1.controlcraft.content.links.integration;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import net.minecraft.core.BlockPos;

public interface IWirelessLinkProvider {
    public NamedComponent linkCircuit();

    public boolean useDecimalNetwork();

    public BlockPos m_58899_();

    public boolean m_58901_();
}

