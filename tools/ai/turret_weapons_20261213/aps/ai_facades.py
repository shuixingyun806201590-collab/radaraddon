"""Deterministic lifecycle/ownership observations for the actual AI APS lease classes.

These are behavior-test engine boundaries, never a source of real API declarations.
The separate api/ check uses actual Minecraft/Forge jars for signatures.
"""

def extend(facades):
    def replace(name, old, new):
        if old not in facades[name]:
            raise RuntimeError('Stale APS behavior boundary: '+name)
        facades[name] = facades[name].replace(old, new)

    replace('net/minecraft/core/BlockPos', 'public BlockPos above()', 'public BlockPos immutable(){return this;}public BlockPos above()')
    facades['net/minecraft/nbt/Tag'] = 'public interface Tag {int TAG_BYTE=1;}'
    facades['net/minecraft/nbt/CompoundTag'] = '''public class CompoundTag {
      public final java.util.Map<String,Object> data=new java.util.HashMap<>();
      public int getInt(String k){return data.get(k) instanceof Number n?n.intValue():0;}
      public void putInt(String k,int v){data.put(k,v);}
      public float getFloat(String k){return data.get(k) instanceof Number n?n.floatValue():0;}
      public void putFloat(String k,float v){data.put(k,v);}
      public boolean getBoolean(String k){return data.get(k) instanceof Boolean b&&b;}
      public void putBoolean(String k,boolean b){data.put(k,b);}
      public boolean contains(String k,int type){return type==Tag.TAG_BYTE&&data.get(k) instanceof Boolean;}
      public void remove(String k){data.remove(k);}
      public CompoundTag copy(){CompoundTag t=new CompoundTag();data.forEach((k,v)->t.data.put(k,v instanceof CompoundTag c?c.copy():v));return t;}
    }'''
    replace('net/minecraft/world/level/Level', 'public boolean client;', 'public boolean client;public boolean live=true;')
    replace('net/minecraft/server/level/ServerLevel', 'public ServerLevel getServer(){return this;}',
            'public ServerLevel server=this;public boolean mainThread=true;public ServerLevel getServer(){return server;}public boolean isSameThread(){return mainThread;}')
    replace('net/minecraft/world/level/block/entity/BlockEntity',
            'public void load(net.minecraft.nbt.CompoundTag t){}protected void saveAdditional(net.minecraft.nbt.CompoundTag t){}',
            '''private net.minecraft.nbt.CompoundTag persistent=new net.minecraft.nbt.CompoundTag();
            public net.minecraft.nbt.CompoundTag getPersistentData(){return persistent;}
            public void load(net.minecraft.nbt.CompoundTag t){Object p=t.data.get("ForgeData");persistent=p instanceof net.minecraft.nbt.CompoundTag c?c.copy():new net.minecraft.nbt.CompoundTag();}
            protected void saveAdditional(net.minecraft.nbt.CompoundTag t){t.data.put("ForgeData",persistent.copy());}''')
    replace('net/minecraft/world/level/block/entity/BlockEntity', 'public boolean isRemoved(){return remove;}',
            'public boolean isRemoved(){return remove;}public void setRemoved(){remove=true;}')
    facades['net/minecraftforge/event/level/LevelEvent'] = '''public class LevelEvent {
      public static class Unload {private final net.minecraft.world.level.Level level;
        public Unload(net.minecraft.world.level.Level l){level=l;}public net.minecraft.world.level.Level getLevel(){return level;}}
    }'''
    replace('com/yourname/radaraddon/vs2/VS2ReflectionHelper', 'return l!=null;', 'return l!=null&&l.live;')
    replace('com/yourname/radaraddon/vs2/VsPhysics', 'public static Object ship;',
            '''public static Object ship;public static boolean shipLoaded=true;
            public static boolean isLiveLevel(net.minecraft.world.level.Level l){return l!=null&&l.live;}
            public static Object loadedShipById(net.minecraft.world.level.Level l,long id){return shipLoaded&&isLiveLevel(l)&&id==7?ship:null;}''')
    facades['com/yourname/radaraddon/contraption/weapon/WeaponAddress'] = '''public record WeaponAddress(java.util.UUID entity,net.minecraft.core.BlockPos local) {}'''
    replace('com/yourname/radaraddon/contraption/weapon/WeaponMount', 'public Object ship;',
            'public Object ship;public java.util.UUID identity=java.util.UUID.randomUUID();')
    replace('com/yourname/radaraddon/contraption/weapon/WeaponMount', 'world=parent.world;anchor=parent.anchor;',
            'world=parent.world;identity=parent.identity;anchor=parent.anchor;')
    replace('com/yourname/radaraddon/contraption/weapon/WeaponMount', 'public Object motherShip(){return ship;}',
            '''public Object motherShip(){return ship;}
            public long motherShipId(){return com.yourname.radaraddon.vs2.VsPhysics.shipId(ship);}
            public WeaponAddress address(){return new WeaponAddress(identity,local);}''')
