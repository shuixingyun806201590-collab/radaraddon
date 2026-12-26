"""Exercise production staging against a tiny isolated world. No game or player files."""
import subprocess
import tempfile
from pathlib import Path

src = Path(__file__).resolve().parents[3] / "src/main/java/com/yourname/radaraddon"
campaign = "com.yourname.radaraddon.campaign"
schematic = "com.verr1.taov.unstable.data.schematic"
schem = "net.spaceeye.valkyrien_ship_schematics"
mc = "net.minecraft."
addon = "com.yourname.radaraddon."
imports = """
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.server.level.ServerLevel;
import com.verr1.taov.unstable.data.schematic.*;
import java.util.*;
"""


def fixture(name, definition):
    package, simple = name.rsplit(".", 1)
    path = root / (name.replace(".", "/") + ".java")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("package " + package + ";\n" + imports + "public " + definition.replace("@@", simple), encoding="utf8")


def setup():
    fixture(mc+"core.BlockPos", """record @@(int x,int y,int z) {
        public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
        public BlockPos offset(int a,int b,int c){return new BlockPos(x+a,y+b,z+c);}
    }""")
    fixture(mc+"nbt.CompoundTag", """class @@ {
        public int n=3, bytes=12;
        public int sizeInBytes(){return bytes;}
        public CompoundTag copy(){var t=new CompoundTag(); t.n=n; return t;}
    }""")
    fixture(mc+"world.level.block.state.BlockState", """record @@(Object getBlock, boolean isAir, boolean hasBlockEntity) {}""")
    fixture(mc+"world.level.block.Blocks", """class @@ {
        public static final Blocks AIR=new Blocks();
        public BlockState defaultBlockState(){return new BlockState(this,true,false);}
    }""")
    fixture(mc+"world.level.block.entity.BlockEntity", """class @@ {
        public static int loads;
        public void load(CompoundTag tag){assert tag.n==4; loads++; tag.n=100;}
    }""")
    fixture(mc+"server.level.ServerLevel", """class @@ {
        public List<BlockPos> written=new ArrayList<>();
        public ServerLevel getServer(){return this;} public float getAverageTickTime(){return 10;}
        public BlockState getBlockState(BlockPos p){return new BlockState(null,true,false);}
        public boolean setBlock(BlockPos p,BlockState b,int flags){assert flags==34; written.add(p); return true;}
        public boolean missing; public BlockEntity getBlockEntity(BlockPos p){return missing?null:new BlockEntity();}
    }""")
    taov="com.verr1.taov."
    fixture("org.joml.Quaterniond","class @@ {}")
    fixture(taov+"foundation.data.battles.AIVehicleBlackboard","class @@ {}")
    fixture(taov+"util.TaovAISpawningUtils","class @@ {public static Object AI_INFO;}")
    fixture(taov+"unstable.management.AISpawnResult","""class @@ {
        public static final AISpawnResult NOT_AVAILABLE=new AISpawnResult(0);
        public enum Status { SUCCESS }
        public Status status;
        public long id;
        public AISpawnResult(long value){id=value;if(value>0)status=Status.SUCCESS;}
    }""")
    fixture(taov+"unstable.valkyrienskies.attachments.AIBlockNetwork","""class @@ {
        public static AIBlockNetwork getOrCreate(Object ship){return new AIBlockNetwork();}
        public AIBlockNetwork getAttachedData(){return this;}
        public void set(Object k,Object v){}
        public void onPreRepair(){}
        public void onPostRepair(){}
        public void onSpawn(){}
    }""")
    fixture(schematic+".SchematicDropSuppressor","""class @@ implements AutoCloseable {
        public static boolean active;
        public static SchematicDropSuppressor suppressDrops(){assert !active;active=true;return new SchematicDropSuppressor();}
        public void close(){active=false;}
    }""")
    fixture(addon+"arena.TaovAiBridge","""class @@ {
        public static boolean claimBlank(ServerLevel l,com.verr1.taov.unstable.AIServer pool,long id){
            assert pool.available;pool.available=false;return true;
        }
        public static boolean purge(ServerLevel l,long id){
            assert !SchematicDropSuppressor.active;
            com.verr1.taov.unstable.AIServer.MANAGER.purged++;return true;
        }
    }""")
    fixture("org.joml.Vector3d", "record @@(double x,double y,double z) { public Vector3d(){this(0,0,0);} }")
    fixture("org.joml.primitives.AABBic", "interface @@ {}")
    fixture("kotlin.Pair", "record @@<A,B>(A a,B b) {}")
    fixture(schem+".interfaces.ICopyableBlock", """interface @@ {
        default void onPaste(ServerLevel l,BlockPos p,BlockState s,Map ids,Map transforms,CompoundTag t) {
            assert t.n==3 && ids.get(5L).equals(6L); t.n++;
        }
    }""")
    fixture(schem+".containers.v1.BlockItem", "record @@(int getPaletteId,int getExtraDataId) {}")
    fixture(schematic+".SchematicKey","record @@(String ns,String name) {public String getFullName(){return name;}}")
    fixture(schematic+".AISchematic", """class @@ implements net.spaceeye.valkyrien_ship_schematics.interfaces.ICopyableBlock {
        private final AISchematic blockData=this,offsetPalette=this;
        public final List<CompoundTag> savedBeTags=List.of(new CompoundTag());
        private final long oldShipId=5;
        private final BlockPos oldShipChunkCenter=new BlockPos(0,0,0);
        public int glue, resolves;
        public final Map<BlockPos,Map<BlockPos,Object>> grid=new LinkedHashMap<>();
        public Map<?,?> getBlocks(){return grid;}
        public BlockState fromId(int id){resolves++; return new BlockState(this,id==0,true);}
        private void repairSuperGlue(ServerLevel l,org.joml.primitives.AABBic box,BlockPos center){glue++;}
        public AISchematic(int size) {
            for(int i=size-1;i>=0;i--){
                int x=i%160-80, z=(i/160)%160-80, y=i/25600;
                grid.computeIfAbsent(new BlockPos(x>>4,0,z>>4),k->new LinkedHashMap<>())
                    .put(new BlockPos(x&15,y,z&15),new net.spaceeye.valkyrien_ship_schematics.containers.v1.BlockItem(1,0));
            }
        }
    }""")
    fixture("com.verr1.taov.unstable.AIServer","""class @@ {
        public static final AIServer SCHEMATICS_MANAGER=new AIServer();
        public static AISchematic current;
        public static final AIServer MANAGER=SCHEMATICS_MANAGER;
        public Object ship=new Object();
        public ServerLevel level=new ServerLevel();
        public boolean available=true;
        public int purged;
        public BlockPos center=new BlockPos(0,0,0);
        public Optional<Object> getShipOf(long id){return Optional.of(ship);}
        public boolean isInPool(long id){return available;}
        public boolean isAI(long id){return true;}
        public Optional<AIServer> getDataOf(long id){return Optional.of(this);}
        public Optional<ServerLevel> getLevelOf(long id){return Optional.of(level);}
        public void setDirty(){}
        public com.verr1.taov.unstable.management.AISpawnResult spawn(Object... args){throw new AssertionError();}
        public AISchematic getLoaded(SchematicKey k){return current;}
    }""")
    fixture(addon+"RadarAddonMod","""class @@ {
        public static final RadarAddonMod LOGGER=new RadarAddonMod();
        public void error(String s,Object... args){} public void warn(String s,Object... args){} public void info(String s,Object... args){}
    }""")
    fixture(addon+"world.FlightWorkPressure","class @@ { public static int level(){return 0;} }")
    fixture(addon+"dhground.DhGroundMemoryGuard","class @@ { public static boolean hot; public static boolean emergency(){return hot;} }")
    fixture(campaign+".CampaignUnit","""class @@ {
        public UUID id=UUID.randomUUID(); public long shipId; public boolean alive=true;
        public boolean alive(){return alive;} public String blueprint="test:a",representation="VIRTUAL";
    }""")
    fixture(campaign+".CampaignSavedData","class @@ { public long clock; public Map<UUID,CampaignUnit> units=new HashMap<>(); }")
    fixture(campaign+".CampaignFlightRuntime","class @@ { static boolean fixed(CampaignUnit u){return true;} }")
    fixture(campaign+".CampaignBudget","class @@ { static long remaining(){return 6000000;} }")


def client():
    vsr = addon+"client.vsr."
    forge = "net.minecraftforge."
    fixture(forge+"api.distmarker.Dist","enum @@ { CLIENT }")
    fixture(forge+"eventbus.api.SubscribeEvent","@interface @@ {}")
    fixture(forge+"fml.common.Mod","class @@ { public @interface EventBusSubscriber { String modid(); net.minecraftforge.api.distmarker.Dist value(); } }")
    fixture(forge+"event.TickEvent","class @@ { public enum Phase { END } public static class ClientTickEvent { public Phase phase=Phase.END; } }")
    fixture(mc+"world.phys.Vec3","class @@ {public double x,y,z;}")
    fixture(mc+"world.phys.AABB","class @@ {public AABB(Vec3 a,Vec3 b){} public double minX,maxX,minY,maxY,minZ,maxZ; public double getXsize(){return maxX-minX;} public double getZsize(){return maxZ-minZ;}}")
    fixture(mc+"world.level.ChunkPos","record @@(long toLong) {public static int getX(long key){return (int)key;} public static int getZ(long key){return 0;} public static long asLong(int x,int z){return x;}}")
    fixture(mc+"world.level.Level","class @@ {}")
    fixture(mc+"world.level.chunk.LevelChunkSection","class @@ {public static boolean air; public boolean hasOnlyAir(){return air;}}")
    fixture(mc+"world.level.chunk.LevelChunk","""class @@ {
        public static int count=24;
        int x; public LevelChunk(int x){this.x=x;}
        public net.minecraft.world.level.ChunkPos getPos(){return new net.minecraft.world.level.ChunkPos(x);}
        public LevelChunkSection[] getSections(){return new LevelChunkSection[count];}
        public LevelChunkSection getSection(int i){return new LevelChunkSection();}
    }""")
    fixture(mc+"world.level.chunk.EmptyLevelChunk","class @@ extends LevelChunk {public EmptyLevelChunk(int x){super(x);}}")
    fixture(mc+"client.multiplayer.ClientLevel","""class @@ extends net.minecraft.world.level.Level {
        public int getSectionsCount(){return 24;}
        public static int mode;
        public ClientLevel getChunkSource(){return this;}
        public net.minecraft.world.level.chunk.LevelChunk getChunk(int x,int z,boolean force){
            assert !force;
            if(mode==1)return new net.minecraft.world.level.chunk.EmptyLevelChunk(x);
            return x==2 ? null : new net.minecraft.world.level.chunk.LevelChunk(mode==2?x+1:x);
        }
        public int getMinSection(){return -4;} public int getMaxSection(){return 20;}
        public int getSectionIndexFromSectionY(int y){return y+4;}
    }""")
    fixture(mc+"client.renderer.LevelRenderer","""class @@ {
        public List<String> dirty=new ArrayList<>();
        public void setSectionDirty(int x,int y,int z){dirty.add(x+"/"+y);}
    }""")
    fixture(mc+"client.Minecraft","""class @@ {
        public static Minecraft INSTANCE=new Minecraft();
        public Minecraft player=this;
        public net.minecraft.world.phys.Vec3 position(){return new net.minecraft.world.phys.Vec3();}
        public static Minecraft getInstance(){return INSTANCE;}
        public net.minecraft.client.multiplayer.ClientLevel level=new net.minecraft.client.multiplayer.ClientLevel();
        public net.minecraft.client.renderer.LevelRenderer levelRenderer=new net.minecraft.client.renderer.LevelRenderer();
    }""")
    fixture(addon+"RadarAddonLog","class @@ {public static void info(String s){} public static void warn(String s,Throwable t){throw new AssertionError(t);}}")
    fixture(addon+"world.FlightFramePressure","class @@ {public static int pressure; public static int local(){return pressure;}}")
    fixture(addon+"vs2.VsPhysics","""class @@ {
        public static boolean relocate=true;
        public static org.joml.primitives.AABBic localVoxelBounds(Object s){return null;}
        public static boolean teleportPose(Object... args){return relocate;}
        public static boolean setStatic(Object s,boolean value){return true;}
        public static Object ship=new Object();
        public static long shipId(Object o){return 1L;}
        public static boolean knownElsewhere(Object l,Object o){return false;}
        public static boolean claim=true;
        public static boolean inChunkClaim(Object o,int x,int z){return claim;}
        public static List<Object> allShips(Object l){return List.of(ship);}
        public static boolean isLiveLevel(Object l){return true;}
        public static long[] keys={1,2,3}; public static long[] activeChunks(Object o){return keys;}
        public static net.minecraft.world.phys.AABB localBounds(Object o){return null;}
        public static net.minecraft.world.phys.AABB worldBounds(Object o){return null;}
        public static net.minecraft.world.phys.Vec3 worldPos(Object o){return new net.minecraft.world.phys.Vec3();}
    }""")
    fixture(vsr+"ShipRenderHealConfig","class @@ {static int AUTO_HEAL,LOG_HEALS,REPAIR_MISSING; static boolean get(int key,boolean value){return true;}}")
    fixture(vsr+"EmbeddiumSectionProbe","""class @@ {
        static final int UNKNOWN=0,PENDING=5;
        static int repairs;
        static boolean available(){return true;}
        static boolean staleGeometry(Object level,int x,int y,int z){return false;}
        static int state(Object level,int x,int y,int z){return 2;}
        static boolean ensureChunkSections(Object level,int x,int z){repairs++; return true;}
    }""")
    fixture(vsr+"ClientChecks","""class @@ {
        static final net.minecraft.client.Minecraft MC=net.minecraft.client.Minecraft.getInstance();
        static final net.minecraftforge.event.TickEvent.ClientTickEvent EVENT=new net.minecraftforge.event.TickEvent.ClientTickEvent();
        static void step(int n,int cap){
            for(int i=0;i<n;i++){
                int before=MC.levelRenderer.dirty.size();
                ShipRenderHealClient.onClientTick(EVENT);
                assert MC.levelRenderer.dirty.size()-before<=cap;
            }
        }
        static void reset(){
            MC.level=new net.minecraft.client.multiplayer.ClientLevel();
            MC.levelRenderer.dirty.clear();
            EmbeddiumSectionProbe.repairs=0;
        }
        public static void main(String[] args) {
            Object ship=com.yourname.radaraddon.vs2.VsPhysics.ship;
            var h=ShipRenderHealClient.heal(MC.level,ship,false);
            assert h.scanned()==48 && h.sections()==48 && h.missingChunks()==1 && h.recreatedChunks()==2;
            var expected=new ArrayList<>(MC.levelRenderer.dirty);
            for(int hot=0;hot<2;hot++){
                reset();
                com.yourname.radaraddon.world.FlightFramePressure.pressure=hot;
                step(69,hot==0?8:4);
                assert expected.equals(MC.levelRenderer.dirty) && EmbeddiumSectionProbe.repairs==2;
            }
            reset(); step(30,4);
            int before=MC.levelRenderer.dirty.size();
            assert before>0 && before<=4;
            com.yourname.radaraddon.vs2.VsPhysics.ship=new Object();
            step(15,4);
            assert before==MC.levelRenderer.dirty.size();
            reset(); step(30,4); reset(); step(29,4);
            assert MC.levelRenderer.dirty.isEmpty();
            reset();
            com.yourname.radaraddon.vs2.VsPhysics.keys=java.util.stream.LongStream.range(10,60).toArray();
            com.yourname.radaraddon.world.FlightFramePressure.pressure=0;
            step(210,8);
            assert new HashSet<>(MC.levelRenderer.dirty).size()==1200;
            System.out.println("client per-tick caps, missing chunk, resume order, recreation, identity and world reset passed");
        }
    }""")


if __name__ == "__main__":
  with tempfile.TemporaryDirectory() as folder:
    root=Path(folder)
    setup()
    client()
    java=[str(src/"campaign"/(n+".java")) for n in ("AssemblySlices","AircraftStaging","AircraftLayout","AssemblyTrace","CampaignAirframe")]
    java.extend(str(src/"client/vsr"/(n+".java")) for n in ("ShipRenderHealClient","ShipRenderHealResult"))
    java.append(str(src/"vsr/ShipRenderHealPlan.java"))
    java.extend(str(f) for f in root.rglob("*.java"))
    java.append(str(Path(__file__).with_name("StagingChecks.java")))
    subprocess.run(["javac","-J-Xmx256m","-proc:none","--release","17","-encoding","UTF-8","-d",folder,*java],check=True)
    subprocess.run(["java","-ea","-Xmx192m","-cp",folder,campaign+".StagingChecks"],check=True)
    subprocess.run(["java","-ea","-Xmx128m","-cp",folder,addon+"client.vsr.ClientChecks"],check=True)
