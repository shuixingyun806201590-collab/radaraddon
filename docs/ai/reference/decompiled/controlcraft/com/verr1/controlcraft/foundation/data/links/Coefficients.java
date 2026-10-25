/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.data.links;

import com.verr1.controlcraft.foundation.data.links.StringDouble;
import java.util.List;

public record Coefficients(List<StringDouble> content) {
    public static final Coefficients EMPTY = new Coefficients(List.of());
}

