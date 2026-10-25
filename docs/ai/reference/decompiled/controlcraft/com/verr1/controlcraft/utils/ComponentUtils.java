/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.utils;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

public class ComponentUtils {
    public static List<Component> literals(String ... components) {
        ArrayList<Component> list = new ArrayList<Component>();
        for (String component : components) {
            list.add((Component)Component.m_237113_((String)component));
        }
        return list;
    }

    public static List<Component> translatables(String ... keys) {
        ArrayList<Component> list = new ArrayList<Component>();
        for (String key : keys) {
            list.add((Component)Component.m_237115_((String)key));
        }
        return list;
    }
}

