/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.ByteTag
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.DoubleTag
 *  net.minecraft.nbt.EndTag
 *  net.minecraft.nbt.FloatTag
 *  net.minecraft.nbt.IntTag
 *  net.minecraft.nbt.ListTag
 *  net.minecraft.nbt.LongTag
 *  net.minecraft.nbt.NumericTag
 *  net.minecraft.nbt.StringTag
 *  net.minecraft.nbt.Tag
 */
package com.verr1.controlcraft.content.links.computer.lua;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.EndTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

public class LuaNbtSerializer {
    public static Tag serialize(Object obj) {
        if (obj == null) {
            return EndTag.f_128534_;
        }
        if (obj instanceof String) {
            String str = (String)obj;
            return StringTag.m_129297_((String)str);
        }
        if (obj instanceof Double) {
            Double d = (Double)obj;
            return DoubleTag.m_128500_((double)d);
        }
        if (obj instanceof Integer) {
            Integer i = (Integer)obj;
            return IntTag.m_128679_((int)i);
        }
        if (obj instanceof Boolean) {
            Boolean b = (Boolean)obj;
            return ByteTag.m_128266_((byte)(b != false ? (byte)1 : 0));
        }
        if (obj instanceof Float) {
            Float f = (Float)obj;
            return FloatTag.m_128566_((float)f.floatValue());
        }
        if (obj instanceof Long) {
            Long l = (Long)obj;
            return LongTag.m_128882_((long)l);
        }
        if (obj instanceof Byte || obj instanceof Short) {
            return IntTag.m_128679_((int)((Number)obj).intValue());
        }
        if (obj instanceof Map) {
            Map map = (Map)obj;
            CompoundTag compound = new CompoundTag();
            for (Map.Entry entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                Tag valueTag = LuaNbtSerializer.serialize(entry.getValue());
                if (valueTag == EndTag.f_128534_) continue;
                compound.m_128365_(key, valueTag);
            }
            return compound;
        }
        if (obj instanceof List) {
            List list = (List)obj;
            ListTag listTag = new ListTag();
            for (Object item : list) {
                Tag itemTag = LuaNbtSerializer.serialize(item);
                if (itemTag == EndTag.f_128534_) continue;
                listTag.add((Object)itemTag);
            }
            return listTag;
        }
        return StringTag.m_129297_((String)obj.toString());
    }

    public static Object deserialize(Tag tag) {
        if (tag == null || tag instanceof EndTag) {
            return null;
        }
        if (tag instanceof StringTag) {
            StringTag strTag = (StringTag)tag;
            return strTag.m_7916_();
        }
        if (tag instanceof NumericTag) {
            NumericTag numTag = (NumericTag)tag;
            if (tag instanceof DoubleTag) {
                return numTag.m_7061_();
            }
            if (tag instanceof IntTag) {
                return numTag.m_7047_();
            }
            if (tag instanceof ByteTag) {
                return numTag.m_7063_() != 0;
            }
            if (tag instanceof FloatTag) {
                return Float.valueOf(numTag.m_7057_());
            }
            if (tag instanceof LongTag) {
                return numTag.m_7046_();
            }
            return numTag.m_7061_();
        }
        if (tag instanceof CompoundTag) {
            CompoundTag compound = (CompoundTag)tag;
            HashMap<String, Object> map = new HashMap<String, Object>();
            for (String key : compound.m_128431_()) {
                map.put(key, LuaNbtSerializer.deserialize(compound.m_128423_(key)));
            }
            return map;
        }
        if (tag instanceof ListTag) {
            ListTag list = (ListTag)tag;
            ArrayList<Object> javaList = new ArrayList<Object>();
            for (Tag item : list) {
                javaList.add(LuaNbtSerializer.deserialize(item));
            }
            return javaList;
        }
        return tag.m_7916_();
    }
}

