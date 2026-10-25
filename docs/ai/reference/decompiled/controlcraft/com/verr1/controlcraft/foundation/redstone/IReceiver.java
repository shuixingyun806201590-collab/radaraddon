/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.redstone;

import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;

public interface IReceiver {
    public static final NetworkKey FIELD = NetworkKey.create("field_");

    public DirectReceiver receiver();

    public String receiverName();
}

