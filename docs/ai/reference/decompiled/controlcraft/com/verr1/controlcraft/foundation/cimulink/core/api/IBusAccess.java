/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.core.api;

import com.verr1.controlcraft.content.links.integration.LuaBlockEntity;

public interface IBusAccess {
    public static final IBusAccess EMPTY = new IBusAccess(){

        @Override
        public double retrieve(String componentName, String port) {
            return 0.0;
        }

        @Override
        public void propagate(String componentName, String port, double value) {
        }
    };

    public double retrieve(String var1, String var2);

    public void propagate(String var1, String var2, double var3);

    public static IBusAccess of(final LuaBlockEntity be) {
        return new IBusAccess(){

            @Override
            public double retrieve(String componentName, String port) {
                return be.retrieveFrom(componentName, port);
            }

            @Override
            public void propagate(String componentName, String port, double value) {
                be.propagateTo(componentName, port, value);
            }
        };
    }
}

