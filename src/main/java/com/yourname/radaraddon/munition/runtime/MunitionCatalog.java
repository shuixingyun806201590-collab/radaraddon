package com.yourname.radaraddon.munition.runtime;

import net.minecraft.world.entity.Entity;
import java.util.*;

/** Built once on both sides. No runtime mutation, registration order or subclass fallback. */
public final class MunitionCatalog {
    private final Map<Integer,MunitionDefinition> kinds;
    private final Map<String,MunitionDefinition> ids;
    private final Map<Class<?>,MunitionDefinition> classes;
    public MunitionCatalog(Collection<MunitionDefinition> definitions) {
        Map<Integer,MunitionDefinition> k=new HashMap<>();
        Map<String,MunitionDefinition> i=new HashMap<>();
        Map<Class<?>,MunitionDefinition> c=new HashMap<>();
        for(MunitionDefinition d:definitions) {
            if(k.putIfAbsent(d.kind(),d)!=null || i.putIfAbsent(d.id(),d)!=null || c.putIfAbsent(d.entityClass(),d)!=null)
                throw new IllegalArgumentException("Duplicate munition registration: "+d.id());
        }
        kinds=Map.copyOf(k); ids=Map.copyOf(i); classes=Map.copyOf(c);
    }
    public MunitionDefinition byKind(int kind) { return kinds.get(kind); }
    public MunitionDefinition byId(String id) { return ids.get(id); }
    public MunitionDefinition byEntity(Entity entity) { return entity==null?null:classes.get(entity.getClass()); }
    public Collection<MunitionDefinition> definitions() { return ids.values(); }
    public MunitionDefinition requireKind(int kind) {
        MunitionDefinition d=byKind(kind);
        if(d==null)throw new IllegalArgumentException("Unknown munition kind: "+kind);
        return d;
    }
}
