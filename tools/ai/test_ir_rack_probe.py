"""Replay cockpit packets through the production probe, server handler, IR scene and rack judge."""
from test_ir_moving_scene import LOCAL, MC, P, SERVER, STUBS, run_fixture, stub

NET = P + "network."


def extend_stub(name, code):
    path = name.replace(".", "/") + ".java"
    before, _, tail = STUBS[path].rpartition("}")
    STUBS[path] = before + code + "}" + tail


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
    return run_fixture(LOCAL.parents[1], "IrRackProbeChecks", ["network/SetHudCuesPacket.java", "radar/IrRackProbe.java"])


if __name__ == "__main__":
    raise SystemExit(main())
