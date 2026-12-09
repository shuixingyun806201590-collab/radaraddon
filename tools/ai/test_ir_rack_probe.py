"""Replay cockpit packets through the production probe, server handler, IR scene and rack judge."""
from test_ir_moving_scene import LOCAL, MC, P, SERVER, STUBS, method, run_fixture, stub

NET = P + "network."


def extend_stub(name, code):
    path = name.replace(".", "/") + ".java"
    before, _, tail = STUBS[path].rpartition("}")
    STUBS[path] = before + code + "}" + tail


def use_air_classifier():
    """Keep the production classification between the packet and rack observation."""
    STUBS.pop(P.replace(".", "/") + "radar/AirTargetCheck.java")
    extend_stub(MC+"world.entity.Entity", """
        public net.minecraft.nbt.CompoundTag getPersistentData(){return new net.minecraft.nbt.CompoundTag();}
    """)
    extend_stub(MC+"nbt.CompoundTag", "public boolean getBoolean(String key){return false;}")
    extend_stub(MC+"world.entity.LivingEntity", """
        public boolean isInWater(){return false;} public double getY(){return 0;}
        public BlockPos blockPosition(){return BlockPos.ZERO;}
    """)
    stub(P+"fleet.FleetRound", """class $ {
        public static FleetRound of(Object entity){return null;} public boolean airToAir(){return false;}
    }""")
    kind = P.replace(".", "/") + "guidance/aam/AamKind.java"
    STUBS[kind] = STUBS[kind].replace("ARH_FOX3_FAR }", """ARH_FOX3_FAR;
        public static boolean isVlsMunitionName(String name){return false;}
        public static boolean isFarAamName(String name){return false;}
        public static boolean isMediumAamName(String name){return false;}
    }""")
    stub(P+"sensor.RadarSpan", "class $ {public long shipId;}")
    stub(P+"sensor.RadarFrame", """class $ {
        public List<RadarSpan> spans; public Object clutter,quality,illuminates,jam;
        public RadarFrame(List<RadarSpan> spans,Object clutter,Object quality,Object illuminates,Object jam){
            this.spans=spans;this.clutter=clutter;this.quality=quality;this.illuminates=illuminates;this.jam=jam;
        }
    }""")
    stub(P+"campaign.CampaignUnit", """class $ {
        public long contact; public CampaignKind kind=CampaignKind.FIGHTER; public Vec3 pos,vel;
        public boolean alive(){return true;} public boolean live(){return true;}
    }""")
    stub(P+"campaign.CampaignSavedData", """class $ {
        public static boolean contactId(long id){return false;}
        public static CampaignSavedData get(Level level){return null;}
        public Map<Long,CampaignUnit> units;
    }""")
    stub(P+"campaign.CampaignRuntime", """class $ {
        public static Map<Long,CampaignUnit> units=new HashMap<>();
        public static boolean enabled(Level level){return false;}
        public static CampaignUnit unit(Level level,long id){return units.get(id);}
    }""")
    STUBS.pop(P.replace(".", "/") + "campaign/PlayerAirFeel.java")
    stub(P+"munitions.AiCombatMass", """class $ {
        public static boolean isTaovAi(long id){return com.yourname.radaraddon.compat.taov.TaovAllyIff.types.containsKey(id);}
        public static void clear(long id){}
    }""")
    type_source = (LOCAL.parents[1]/"src/main/java/com/yourname/radaraddon/compat/taov/TaovAllyIff.java").read_text()
    aircraft = method(type_source, "public static boolean isAircraftType(String type)")
    stub(P+"compat.taov.TaovAllyIff", """class $ {
        public static Map<Long,String> types=new HashMap<>();
        public static Set<Long> flightControllers=new HashSet<>();
        public static String aiType(ServerLevel level,long id){return types.get(id);}
        public static boolean hasFlightController(ServerLevel level,long id){return flightControllers.contains(id);}
        """ + aircraft + "\n}")
    stub(MC+"world.phys.AABB", """class $ {
        public final double minX,minY,minZ,maxX,maxY,maxZ;
        public AABB(Vec3 a,Vec3 b){this(a.x,a.y,a.z,b.x,b.y,b.z);}
        public AABB(double x,double y,double z,double a,double b,double c){minX=x;minY=y;minZ=z;maxX=a;maxY=b;maxZ=c;}
        public AABB inflate(double pad){return this;}
        public double getXsize(){return maxX-minX;} public double getYsize(){return maxY-minY;}
        public double getZsize(){return maxZ-minZ;}
    }""")
    physics = P.replace(".", "/") + "vs2/VsPhysics.java"
    old = method(STUBS[physics], "public static AABB worldBounds(")
    STUBS[physics] = STUBS[physics].replace(old, """public static AABB worldBounds(Object ship){
        widthReads++; Vec3 pos=((Hull)ship).position;
        return new AABB(pos.add(-6,-4,-8),pos.add(6,4,8));
    }""")
    extend_stub(P+"vs2.VsPhysics", "public static AABB transformedHullBounds(Object ship){return worldBounds(ship);}")
    stub(MC+"util.Mth", "class $ {public static int floor(double value){return (int)Math.floor(value);}}")
    extend_stub(SERVER+"ServerLevel", """
        public int ground=63; public boolean terrain=true;
        public ServerLevel getChunkSource(){return this;}
        public ServerLevel getChunkNow(int x,int z){return terrain?this:null;}
        public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types type,int x,int z){return ground-1;}
    """)
    src = LOCAL.parents[1]/"src/main/java/com/yourname/radaraddon"
    clearance = method((src/"campaign/CampaignCiws.java").read_text(),
                       "public static boolean airborne(ServerLevel l,@Nullable AABB box,")
    stub(P+"campaign.CampaignCiws", "class $ {" + clearance.replace("@Nullable ", "") + "}")
    height_rule = method((src/"campaign/CampaignIntel.java").read_text(),
                         "public static boolean airborne(double bottom,double floor)")
    extend_stub(P+"campaign.CampaignIntel", "public static final double AIR_CLEARANCE=6;" + height_rule)
    return ["radar/AirTargetCheck.java", "radar/AirTargetRule.java",
            "campaign/CampaignKind.java", "campaign/PlayerAirFeel.java"]


def main():
    extend_stub(MC+"world.level.Level", "public boolean isClientSide;")
    extend_stub(MC+"core.BlockPos", "public static final BlockPos ZERO=new BlockPos();")
    extend_stub(SERVER+"ServerLevel", """
    public Object getBlockState(BlockPos p){return null;} public Object getBlockEntity(BlockPos p){return null;}
    """)
    stub(MC+"network.chat.Component", """record $(String text) {
        public static Component literal(String text){return new Component(text);} }""")
    stub("com.mojang.brigadier.exceptions.CommandSyntaxException", "class $ extends Exception {}")
    stub(MC+"commands.CommandSourceStack", """class $ {
        final net.minecraft.server.level.ServerPlayer p;
        public CommandSourceStack(net.minecraft.server.level.ServerPlayer p){this.p=p;}
        public boolean hasPermission(int n){return p.hasPermissions(n);}
        public net.minecraft.server.level.ServerPlayer getPlayerOrException(){return p;}
        public void sendSuccess(java.util.function.Supplier<net.minecraft.network.chat.Component> s, boolean b){p.sendSystemMessage(s.get());}
    }""")
    stub(SERVER+"ServerPlayer", """class $ {
        final UUID id=UUID.randomUUID(); public boolean op=true; public Object containerMenu;
        public ServerLevel world; public List<String> chat=new ArrayList<>();
        public ServerPlayer(ServerLevel world){this.world=world;}
        public UUID getUUID(){return id;} public boolean hasPermissions(int n){return op;}
        public ServerLevel serverLevel(){return world;} public Level level(){return world;}
        public void sendSystemMessage(net.minecraft.network.chat.Component msg){chat.add(msg.text());}
    }""")
    stub("net.minecraftforge.network.NetworkEvent", """class $ {
        public static class Context {
            public net.minecraft.server.level.ServerPlayer p;
            public Context(net.minecraft.server.level.ServerPlayer p){this.p=p;}
            public void enqueueWork(Runnable work){work.run();}
            public net.minecraft.server.level.ServerPlayer getSender(){return p;} public void setPacketHandled(boolean b){}
        } }""")
    stub(MC+"network.FriendlyByteBuf", """class $ {
        public void writeBlockPos(BlockPos p){} public void writeByte(int v){} public void writeVarLong(long v){}
        public void writeLong(long v){} public void writeBoolean(boolean v){} public void writeVarInt(int v){}
        public BlockPos readBlockPos(){return BlockPos.ZERO;} public int readUnsignedByte(){return 0;}
        public long readLong(){return 0;} public boolean readBoolean(){return false;}
        public long readVarLong(){return 0;} public int readVarInt(){return 0;}
    }""")
    stub(MC+"world.level.block.entity.BlockEntity","class $ {public Level getLevel(){return null;}}")
    stub(P+"block.entity.AirborneRadarBlockEntity","""class $ extends net.minecraft.world.level.block.entity.BlockEntity {
        public void setCues(List<Long> l,ServerLevel s){} }""")
    stub(P+"world.ExistingBlockEntities","""class $ {public static net.minecraft.world.level.block.entity.BlockEntity radarAction(Object p,BlockPos b){return null;}
        public static boolean radarActionNear(Object p,BlockPos b,Object e){return true;} }""")
    stub(P+"menu.TrackingRadarMenu","""class $ {
        public BlockPos getBlockPos(){return BlockPos.ZERO;} public boolean stillValid(Object p){return true;} }""")
    stub(P+"radar.AirborneRadarProfile","class $ {public static final int MAX_CANDIDATES=8;}")
    stub(NET+"NetworkGuards","""class $ {
        public static boolean near=true; public static final double DEFAULT_BLOCK_RANGE=32;
        public static boolean requireNearBlock(Object p,BlockPos b,double d){return near;} }""")
    stub(P+"LaserPodRackScan","""class $ {
        public static Slot classify(Level l,Object state,BlockPos p,Object e){return new Slot();}
        public static class Slot {public byte kind(){return 13;} public byte railKind(int i){return 13;}
        public Slot selectedRail(int i,byte kind){return this;}} }""")
    stub(P+"bread.cannon.ContraptionRackAccess","""class $ {
        public static com.yourname.radaraddon.LaserPodRackScan.Slot classifyAt(Level l,BlockPos p){return null;} }""")
    stub(P+"fleet.FleetRackKinds","class $ {public static byte base(byte n){return n;}}")
    stub(NET+"HandoffAckPacket","record $(BlockPos pos,long ship,boolean captured,String detail,int code,BlockPos rack,int seq,int session) {}")
    stub(NET+"IrSeekerHudPacket","class $ {public IrSeekerHudPacket(Object... values){}}")
    stub(NET+"RadarAddonNetwork","""class $ {public static HandoffAckPacket last;
        public static void sendToClient(Object p,HandoffAckPacket v){last=v;}}""")
    stub(NET+"ExtNetwork","class $ {public static void sendToClient(Object p,IrSeekerHudPacket v){}}")
    stub(P+"RadarAddonMod","""class $ {public static Logger LOGGER=new Logger();
        public static class Logger {public String line; public void debug(String m,Object... v){} public void info(String m,Object... v){line=(String)v[0];} }}""")
    stub(P+"radar.SensorScanOps","class $ {public static boolean clear=true;public static boolean irClear(Level l,Vec3 a,Vec3 b){return clear;}}")
    classifier = use_air_classifier()
    return run_fixture(LOCAL.parents[1], "IrRackProbeChecks",
                       ["network/SetHudCuesPacket.java", "radar/IrRackProbe.java", *classifier])


if __name__ == "__main__":
    raise SystemExit(main())
