/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.utils;

import com.verr1.controlcraft.registry.ControlCraftDataGen;
import com.verr1.controlcraft.utils.ParseUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

public class LangUtils {
    private static final String NAME_SUFFIX = ".name";
    private static final String CLASS_SUFFIX = ".overall";
    private static final String LINE_SUFFIX = ".lines";

    private static String addIndex(String key, int index) {
        return key + "." + index;
    }

    public static <T extends Enum<?>> int descriptionLinesOf(Class<T> clazz, T value) {
        return (int)ParseUtils.tryParseLong(Component.m_237115_((String)(LangUtils.keyOf(clazz, value) + LINE_SUFFIX)).getString());
    }

    public static <T extends Enum<?>> String keyOf(Class<T> clazz, T value) {
        return "vscontrolcraft." + clazz.getSimpleName().toLowerCase() + "." + value.name().toLowerCase();
    }

    public static <T extends Enum<?>> String keyOf(Class<T> clazz) {
        return "vscontrolcraft." + clazz.getSimpleName().toLowerCase() + CLASS_SUFFIX;
    }

    public static <T extends Enum<?>> int descriptionLinesOf(Class<T> clazz) {
        return (int)ParseUtils.tryParseLong(Component.m_237115_((String)(LangUtils.keyOf(clazz) + LINE_SUFFIX)).getString());
    }

    public static <T extends Enum<?>> Component nameOf(Class<T> clazz, T value) {
        String keys = LangUtils.keyOf(clazz, value) + NAME_SUFFIX;
        return Component.m_237115_((String)keys);
    }

    public static <T extends Enum<?>> List<Component> descriptionsOf(Class<T> clazz, T value) {
        String keys = LangUtils.keyOf(clazz, value);
        int totalLines = LangUtils.descriptionLinesOf(clazz, value);
        ArrayList<Component> list = new ArrayList<Component>();
        for (int i = 0; i < totalLines; ++i) {
            String lineKey = LangUtils.addIndex(keys, i);
            list.add((Component)Component.m_237115_((String)lineKey));
        }
        return list;
    }

    public static <T extends Enum<?>> List<Component> descriptionsOf(Class<T> clazz) {
        String keys = LangUtils.keyOf(clazz);
        int totalLines = LangUtils.descriptionLinesOf(clazz);
        ArrayList<Component> list = new ArrayList<Component>();
        for (int i = 0; i < totalLines; ++i) {
            String lineKey = LangUtils.addIndex(keys, i);
            list.add((Component)Component.m_237115_((String)lineKey));
        }
        return list;
    }

    public static <T extends Enum<?>> void registerDefaultDescription(Class<T> clazz, T value, List<Component> descriptions) {
        String mainKey = LangUtils.keyOf(clazz, value);
        int totalLines = descriptions.size();
        ControlCraftDataGen.registerExtraDescriptions(mainKey + LINE_SUFFIX, "" + descriptions.size());
        for (int i = 0; i < totalLines; ++i) {
            String lineKey = LangUtils.addIndex(mainKey, i);
            ControlCraftDataGen.registerExtraDescriptions(lineKey, descriptions.get(i).getString());
        }
    }

    public static <T extends Enum<?>> void registerDefaultName(Class<T> clazz, T value, Component name) {
        String mainKey = LangUtils.keyOf(clazz, value) + NAME_SUFFIX;
        ControlCraftDataGen.registerExtraDescriptions(mainKey, name.getString());
    }

    public static <T extends Enum<?>> void registerDefaultDescription(Class<T> clazz, List<Component> descriptions) {
        String mainKey = LangUtils.keyOf(clazz);
        int totalLines = descriptions.size();
        ControlCraftDataGen.registerExtraDescriptions(mainKey + LINE_SUFFIX, "" + descriptions.size());
        for (int i = 0; i < totalLines; ++i) {
            String lineKey = LangUtils.addIndex(mainKey, i);
            ControlCraftDataGen.registerExtraDescriptions(lineKey, descriptions.get(i).getString());
        }
    }
}

