package net.minecraft.nbt;
import java.util.*;

/** Minimal tag surface for the standalone squad fixture. The mapped run uses Minecraft NBT. */
public class CompoundTag {
    private final Map<String,Object> values=new HashMap<>();
    public void putUUID(String k,UUID v){values.put(k,v);}
    public void putInt(String k,int v){values.put(k,v);}
    public void putBoolean(String k,boolean v){values.put(k,v);}
    public void putString(String k,String v){values.put(k,v);}
    public void putLong(String k,long v){values.put(k,v);}
    public void putLongArray(String k,long[] v){values.put(k,v);}
    public void put(String k,CompoundTag v){values.put(k,v);}
    public boolean hasUUID(String k){return values.get(k) instanceof UUID;}
    public boolean contains(String k){return values.containsKey(k);}
    public UUID getUUID(String k){return (UUID)values.get(k);}
    public int getInt(String k){return (int)values.getOrDefault(k,0);}
    public long getLong(String k){return (long)values.getOrDefault(k,0L);}
    public String getString(String k){return (String)values.getOrDefault(k,"");}
    public boolean getBoolean(String k){return (boolean)values.getOrDefault(k,false);}
    public long[] getLongArray(String k){return (long[])values.getOrDefault(k,new long[0]);}
    public CompoundTag getCompound(String k){return (CompoundTag)values.get(k);}
    public CompoundTag copy(){var tag=new CompoundTag();tag.values.putAll(values);return tag;}
}
