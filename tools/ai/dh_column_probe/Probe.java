import com.yourname.radaraddon.dhground.client.AirTest;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.seibel.distanthorizons.core.file.fullDatafile.V2.FullDataSourceProviderV2;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO;
import com.seibel.distanthorizons.core.wrapperInterfaces.IWrapperFactory;
import com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IBiomeWrapper;
import com.seibel.distanthorizons.api.enums.config.*;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.core.util.FullDataPointUtil;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.nio.file.*;
import com.seibel.distanthorizons.core.render.renderer.RenderParams;
import com.seibel.distanthorizons.core.render.renderer.*;
import com.seibel.distanthorizons.core.util.math.*;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiRenderPass;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiShaderProgram;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.lang.reflect.*;
import com.seibel.distanthorizons.core.dependencyInjection.SingletonInjector;
import com.seibel.distanthorizons.core.wrapperInterfaces.minecraft.*;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IClientLevelWrapper;
import com.seibel.distanthorizons.core.level.IDhClientLevel;
import com.seibel.distanthorizons.core.pos.blockPos.*;
import com.seibel.distanthorizons.core.pos.DhSectionPos;
import com.seibel.distanthorizons.core.render.*;
import com.seibel.distanthorizons.core.render.glObject.GLProxy;
import com.seibel.distanthorizons.core.render.glObject.buffer.*;
import com.seibel.distanthorizons.core.render.renderer.DhTerrainShaderProgram;
import com.seibel.distanthorizons.core.dataObjects.render.ColumnRenderSource;
import com.seibel.distanthorizons.core.util.RenderDataPointUtil;
import com.seibel.distanthorizons.core.util.threading.ThreadPoolUtil;
import com.seibel.distanthorizons.core.enums.EDhDirection;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

public class Probe {
    static IClientLevelWrapper world;
    static IBlockStateWrapper stone;
    static final Map<String,IBlockStateWrapper> fixtureStates = new HashMap<>();
    static IBiomeWrapper biome;
    static FullDataSourceProviderV2 db;
    static IDhClientLevel client;
    static LodQuadTree tree;
    static DhTerrainShaderProgram shader;
    static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(Probe.class.getClassLoader(),new Class[]{type},(o,m,a)->{
            switch(m.getName()) {
                case "getWrappedMcObject":return world;
                case "getFullDataProvider":return db;
                case "getDelayedSetupComplete":return true;
                case "getWrappedClientLevel":case "getLevelWrapper":case "getClientLevelWrapper":return world;
                case "getPlayerBlockPos":return new DhBlockPos(0,90,0);
                case "getCameraExactPosition":return new Vec3d(288,64,32);
                case "getRenderDistance":return 13;
                case "glGenBuffers":return glGenBuffers();
                case "glDeleteBuffers":glDeleteBuffers((int)a[0]);return null;
                case "enableFaceCulling":glEnable(GL_CULL_FACE);return null;
                case "disableFaceCulling":glDisable(GL_CULL_FACE);return null;
                case "disableBlend":glDisable(GL_BLEND);return null;
                case "getDimensionType":return stub(com.seibel.distanthorizons.core.wrapperInterfaces.world.IDimensionTypeWrapper.class);
                case "getDhIdentifier":return "offline";
                case "getSerialString":return type==IBiomeWrapper.class?"minecraft:plains":"minecraft:stone";
                case "deserializeBiomeWrapper":case "deserializeBiomeWrapperOrGetDefault":return biome;
                case "deserializeBlockStateWrapper":case "deserializeBlockStateWrapperOrGetDefault":
                    for (Object arg:a) if(arg instanceof String key && fixtureStates.containsKey(key))return fixtureStates.get(key);
                    return stone;
                case "getRendererIgnoredBlocks":return new HashSet<>();
                case "isSolid":return true;
                case "getOpacity":return 16;
                case "getMaterialId":return (byte)0;
                case "getBlockColor":return 0xff3080ff;
                case "getShade":return 1f;
                case "getDirtBlockColor":return 0xff94663a;
                case "getMinHeight":return -64;
                case "getMaxHeight":return 320;
                case "getHeight":return 384;
                case "getGameDirectory":return new java.io.File(".");
                case "toString":return type.getSimpleName();
                case "hashCode":return System.identityHashCode(o);
                case "equals":return o==a[0];
                case "crashMinecraft":throw new AssertionError(Arrays.toString(a));
            }
            Class<?> r=m.getReturnType();
            if(r==HashSet.class)return new HashSet<>();
            if(r==boolean.class)return false;
            if(r==int.class)return 0;
            if(r==float.class)return 0f;
            if(r==double.class)return 0d;
            if(r==long.class)return 0L;
            return null;
        }));
    }
    static void start() throws Exception {
        if(!glfwInit())throw new AssertionError("GLFW");
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        long w=glfwCreateWindow(256,256,"DH isolated probe",0,0);
        if(w==0)throw new AssertionError("context");
        glfwMakeContextCurrent(w);
        org.lwjgl.opengl.GL.createCapabilities();
        System.out.println("GL "+glGetString(GL_VERSION)+" "+glGetString(GL_RENDERER));
        var di=SingletonInjector.INSTANCE;
        di.bind(IMinecraftClientWrapper.class,stub(IMinecraftClientWrapper.class));
        di.bind(IMinecraftRenderWrapper.class,stub(IMinecraftRenderWrapper.class));
        di.bind(IMinecraftSharedWrapper.class,stub(IMinecraftSharedWrapper.class));
        di.bind(IMinecraftGLWrapper.class,stub(IMinecraftGLWrapper.class));
        di.bind(IWrapperFactory.class,stub(IWrapperFactory.class));
        stone=stub(IBlockStateWrapper.class);biome=stub(IBiomeWrapper.class);
        world=stub(IClientLevelWrapper.class);
        client=stub(IDhClientLevel.class);
        GLProxy.getInstance();
        shader=new DhTerrainShaderProgram();
        shader.bind();
        tree=new LodQuadTree(client,2048,0,0,null);
        Class.forName("com.seibel.distanthorizons.core.config.eventHandlers.presets.ThreadPresetConfigEventHandler");
        ThreadPoolUtil.setupThreadPools();
        System.out.println("DH shader "+shader.getId()+" native tree OK");
    }
    public static void main(String[] args) {
        int rc=1;
        try {start();test();ThreadPoolUtil.shutdownThreadPools();shader.free();rc=0;}
        catch(Throwable t){t.printStackTrace();}
        finally {glfwTerminate();System.exit(rc);}
    }
    static int heading,headingZ;
    static final Map<Long,long[]> ready=new ConcurrentHashMap<>();
    static final Queue<Long> inputs=new ConcurrentLinkedQueue<>();
    static long key(int x){return DhSectionPos.encode((byte)6,x,0);}
    // Synthetic input through the addon's real observed-column DTO. One solid span per column.
    static long[] terrain(int rgb) {
        long[] grid=new long[4096];
        for(int cx=0;cx<4;cx++)for(int cz=0;cz<4;cz++){
            int[] offsets=new int[257],colors=new int[256];
            short[] bottom=new short[256],top=new short[256];
            byte[] kinds=new byte[256],lights=new byte[256*6];
            for(int c=0;c<256;c++){
                int x=cx*16+c/16,z=cz*16+c%16;
                boolean roof=x>=20&&x<44&&z>=20&&z<44;
                offsets[c+1]=c+1;
                bottom[c]=48;top[c]=(short)(roof?70:64);
                kinds[c]=DhGroundObjectChunk.SOLID;
                colors[c]=roof?(rgb&0xffffff):0x40b040;
                lights[c*6+DhGroundObjectChunk.UP]=(byte)0xf0;
            }
            var chunk=new DhGroundObjectChunk(cx,cz,-64,320,1,offsets,bottom,top,colors,kinds,
                    new String[]{"minecraft:stone"},new byte[1],new short[256],lights);
            for(int c=0;c<256;c++){
                int i=chunk.offset(c);
                int light=chunk.light(i,DhGroundObjectChunk.UP);
                grid[64*(cx*16+c/16)+cz*16+c%16]=RenderDataPointUtil.createDataPoint(
                        chunk.top(i)-chunk.minY,chunk.bottom(i)-chunk.minY,0xff000000|chunk.color(i),light>>4,light&15,0);
            }
        }
        return grid;
    }
    static void prepare(long pos,int color){
        ready.put(pos,terrain(color));
        for(var dir:EDhDirection.CARDINAL_COMPASS)ready.putIfAbsent(DhSectionPos.getAdjacentPos(pos,dir),terrain(color));
    }
    public static CompletableFuture<ColumnRenderSource> supply(long center,EDhDirection direction){
        if(direction==null){
            first.compareAndSet(Long.MIN_VALUE,center);
            var gate=barrier;
            if(gate!=null)try{
                if(!gate.await(2,TimeUnit.SECONDS))throw new AssertionError("gate timeout");
            } catch(InterruptedException interrupted){throw new CompletionException(interrupted);}
        }
        long pos=direction==null?center:DhSectionPos.getAdjacentPos(center,direction);
        long[] grid=ready.get(pos);
        if(grid==null)return null;
        inputs.add(pos);
        var source=ColumnRenderSource.createEmpty(pos,1,-64);
        for(int i=0;i<4096;i++)source.renderDataContainer.set(i,grid[i]);
        source.markNotEmpty();
        return CompletableFuture.completedFuture(source);
    }
    public static Comparator<LodRenderSection> order(Comparator<LodRenderSection> base){
        int dx=heading,dz=headingZ;
        if(dx==0 && dz==0)return base;
        return Comparator.<LodRenderSection>comparingInt(s->{
            int x=DhSectionPos.getCenterBlockPosX(s.pos),z=DhSectionPos.getCenterBlockPosZ(s.pos);
            int along=dx*x+dz*z,across=dx*z-dz*x;
            return ready.containsKey(s.pos) && along>0 && along<=512 && Math.abs(across)<=64?0:1;
        }).thenComparing(base);
    }
    static void await(LodRenderSection s,Object old) throws Exception {
        long until=System.nanoTime()+5_000_000_000L;
        while(!s.canRender()||s.bufferContainer==old){
            GLProxy.runRenderThreadTasks();
            if(System.nanoTime()>until)throw new AssertionError("upload timeout "+s+" sources="+inputs);
            Thread.sleep(1);
        }
        if(!s.bufferContainer.buffersUploaded || !s.bufferContainer.hasNonNullVbos())throw new AssertionError("empty upload");
    }
    static int draw(LodRenderSection s) throws Exception {
        shader.bind();
        glViewport(0,0,256,256);
        glEnable(GL_DEPTH_TEST);
        glClearColor(0,0,0,1);
        glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
        glUniformMatrix4fv(shader.uCombinedMatrix,false,new float[]{1/32f,0,0,0, 0,0,-1/128f,0, 0,-1/32f,0,0, 0,0,0,1});
        glUniform1i(shader.uLightMap,0);
        var rb=new RenderBufferHandler(tree);

        Mat4f mat=new Mat4f(new org.joml.Matrix4f());
        var params=new RenderParams(EDhApiRenderPass.OPAQUE,0,mat,mat,world);
        params.exactCameraPosition=new Vec3d(DhSectionPos.getCenterBlockPosX(s.pos),64,DhSectionPos.getCenterBlockPosZ(s.pos));
        if(automatic){
            var p=params.dhProjectionMatrix;
            p.setIdentity();p.m00=1/32f;p.m11=1/128f;p.m22=1/32f;
            rb.buildRenderList(params);
            boolean included=false;
            var list=rb.getColumnRenderBuffers();
            for(int i=0;i<list.size();i++)if(list.get(i)==s.bufferContainer)included=true;
            System.out.println("DH visible list "+list.size()+" included="+included);
            assert included;
        } else rb.getColumnRenderBuffers().add(s.bufferContainer);
        Method pass=LodRenderer.class.getDeclaredMethod("renderLodPass",IDhApiShaderProgram.class,RenderBufferHandler.class,RenderParams.class,boolean.class);
        pass.setAccessible(true);
        LodRenderer.INSTANCE.quadIBO.bind();
        int ibo=glGetInteger(GL_ELEMENT_ARRAY_BUFFER_BINDING);
        int capacity=glGetBufferParameteri(GL_ELEMENT_ARRAY_BUFFER,GL_BUFFER_SIZE);
        if(ibo==0 || !glIsBuffer(ibo) || glGetError()!=0)throw new AssertionError("missing element buffer");
        for(var buf:s.bufferContainer.vbos){
            int count=buf.getVertexCount();
            buf.bind();
            if(!glIsBuffer(buf.getId()) || count<=0 || count%4!=0 || capacity<count/4*6*4 ||
                    glGetBufferParameteri(GL_ARRAY_BUFFER,GL_BUFFER_SIZE)<count*16)throw new AssertionError("invalid VBO");
        }
        pass.invoke(LodRenderer.INSTANCE,shader,rb,params,true);
        java.nio.ByteBuffer pixels=org.lwjgl.BufferUtils.createByteBuffer(256*256*4);
        glReadPixels(0,0,256,256,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
        int err=glGetError();
        if(err!=0)throw new AssertionError("GL err "+err);
        pixels.order(java.nio.ByteOrder.BIG_ENDIAN);
        if(capture!=null){
            var image=new java.awt.image.BufferedImage(256,256,java.awt.image.BufferedImage.TYPE_INT_RGB);
            for(int y=0;y<256;y++)for(int x=0;x<256;x++)image.setRGB(x,255-y,pixels.getInt(4*(256*y+x))>>>8);
            javax.imageio.ImageIO.write(image,"png",new java.io.File(capture+".png"));
            capture=null;
        }
        int center=pixels.order(java.nio.ByteOrder.BIG_ENDIAN).getInt(4*(128*256+128))>>>8;
        int corner=pixels.getInt(4*(30*256+30))>>>8;
        System.out.printf("GPU center=%06x ground=%06x vertices=%d%n",center,corner,s.bufferContainer.vbos[0].getVertexCount());
        assert corner==0x40b040 || corner==0x3080ff;
        return center;
    }
    static volatile CountDownLatch barrier;
    static final AtomicLong first=new AtomicLong(Long.MIN_VALUE);
    static void queue(int dx,int dz,boolean readyAhead,int expected) throws Exception {
        // One spare task slot, keep it occupied until DH has tried the other candidates.
        var counter=new AtomicInteger(ThreadPoolUtil.getRenderLoadingExecutor().getPoolSize());
        var pending=new HashSet<LodRenderSection>();
        ready.clear();inputs.clear();
        for(int x:new int[]{-7,-2,5}){
            long pos=key(x);
            if(x!=5 || readyAhead)prepare(pos,0xffff3030);
            pending.add(new LodRenderSection(pos,tree,client,db,counter));
        }
        long side=DhSectionPos.encode((byte)6,0,6);
        prepare(side,0xffff3030);
        pending.add(new LodRenderSection(side,tree,client,db,counter));
        heading=dx;headingZ=dz;
        first.set(Long.MIN_VALUE);
        Method load=LodQuadTree.class.getDeclaredMethod("loadQueuedSections",DhBlockPos2D.class,HashSet.class);
        load.setAccessible(true);
        var gate=new CountDownLatch(1);barrier=gate;
        try {load.invoke(tree,new DhBlockPos2D(0,0),pending);}
        finally {gate.countDown();barrier=null;}
        long wanted=expected==0?side:key(expected);
        long end=System.nanoTime()+3_000_000_000L;
        while(first.get()==Long.MIN_VALUE && System.nanoTime()<end)Thread.sleep(1);
        System.out.printf("queue heading=%d,%d first=%s eastReady=%s%n",dx,dz,DhSectionPos.toString(first.get()),readyAhead);
        assert first.get()==wanted;
        for(var section:pending)if(section.pos==wanted){
            await(section,null);
            assert draw(section)==0xff3030;
        }
        assert inputs.size()==5;
        for(var section:pending)section.close();
        GLProxy.runRenderThreadTasks();
    }
    static void database(long pos)throws Exception{
        // No user paths. The fixture is created before enabling the overlay.
        Class.forName("dh_sqlite.JDBC");
        Path dir=Files.createDirectory(Path.of("fixture"));
        db=new FullDataSourceProviderV2(client,null,dir.toFile());
        try(var full=FullDataSourceV2.createEmpty(pos)){
            int id=full.mapping.addIfNotPresentAndGetId(biome,stone);
            for(int i=0;i<4096;i++){
                var data=new LongArrayList();
                data.add(FullDataPointUtil.encode(id,16,112,(byte)0,(byte)15));
                full.setSingleColumn(data,i/64,i%64,EDhApiWorldGenerationStep.SURFACE,EDhApiWorldCompressionMode.MERGE_SAME_BLOCKS);
            }
            try(var dto=FullDataSourceV2DTO.CreateFromDataSource(full,EDhApiDataCompressionMode.UNCOMPRESSED)){
                db.repo.save(dto);
            }
        }
        assert db.getTimestampForPos(pos)!=null;
        System.out.println("fixture created");
    }
    static void emptyPlace() throws Exception {
        long pos=key(-5);
        assert db.getTimestampForPos(pos)==null;
        prepare(pos,0xffff3030);
        var s=new LodRenderSection(pos,tree,client,db,new AtomicInteger());
        assert s.uploadRenderDataToGpuAsync();
        await(s,null);
        assert draw(s)==0xff3030;
        Object old=s.bufferContainer;
        ready.clear();
        assert s.uploadRenderDataToGpuAsync();
        long limit=System.nanoTime()+3_000_000_000L;
        while(System.nanoTime()<limit){
            GLProxy.runRenderThreadTasks();
            if(!s.gpuUploadInProgress() && old!=s.bufferContainer)break;
            Thread.sleep(2);
        }
        System.out.println("withdraw empty: old="+(old==s.bufferContainer)+" canRender="+s.canRender()
                +" buffers="+(s.canRender()?s.bufferContainer.vbos.length:-1));
        assert old!=s.bufferContainer;
        assert !s.canRender() || (s.bufferContainer.vbos.length==0 && s.bufferContainer.vbosTransparent.length==0);
        assert db.getTimestampForPos(pos)==null;
        s.close();
        GLProxy.runRenderThreadTasks();
    }
    static String capture;
    static boolean automatic;
    static void nativeTree(long target) throws Exception {
        ready.clear();inputs.clear();
        tree.close();
        tree=new LodQuadTree(client,768,0,0,db);
        long[] data=terrain(0xffff3030);
        for(byte detail=6;detail<=10;detail++)for(int x=-10;x<=10;x++)for(int z=-10;z<=10;z++)
            ready.put(DhSectionPos.encode(detail,x,z),data);
        automatic=true;
        heading=1;headingZ=0;
        var player=new DhBlockPos2D(0,0);
        for(int i=0;i<450;i++){
            tree.tick(player);
            GLProxy.runRenderThreadTasks();
            Thread.sleep(3);
            var section=tree.getValue(target);
            // Allow initial parent/child uploads to settle before issuing the withdrawal. Otherwise a late
            // initial upload can be mistaken for the response to reloadPos in the comparison below.
            if(i>=30 && section!=null && section.getRenderingEnabled() && section.canRender() && !section.gpuUploadInProgress()){
                System.out.println("native tree selected "+DhSectionPos.toString(target)+" after "+(i+1)+" iterations");
                capture="temporary";
                assert draw(section)==0xff3030;
                var previous=section.bufferContainer;
                ready.remove(target);
                tree.reloadPos(target);
                for(int retry=0;retry<450;retry++){
                    tree.tick(player);
                    GLProxy.runRenderThreadTasks();
                    Thread.sleep(3);
                    if(section.bufferContainer!=previous && section.canRender() && !section.gpuUploadInProgress()){
                        capture="restored";
                        assert draw(section)==0x3080ff;
                        System.out.println("PASS automatic selection, reloadPos and native redraw");
                        tree.close();
                        return;
                    }
                }
                throw new AssertionError("native reload timeout");
            }
        }
        throw new AssertionError("tree timeout: expected detail "+tree.calculateExpectedDetailLevel(player,target)+" inputs "+inputs.size());
    }
    static String digest() throws Exception {
        var sha=java.security.MessageDigest.getInstance("SHA-256");
        try(var connection=java.sql.DriverManager.getConnection("jdbc:dh_sqlite:file:fixture/DistantHorizons.sqlite?mode=ro");
            var st=connection.createStatement()){
            for(String name:List.of("FullData","Legacy_FullData_V1","ChunkHash","BeaconBeam")){
                int rows=0;
                try(var r=st.executeQuery("SELECT * FROM "+name)){
                    while(r.next()){
                        rows++;
                        for(int i=1;i<=r.getMetaData().getColumnCount();i++){
                            byte[] value=r.getBytes(i);
                            sha.update(java.nio.ByteBuffer.allocate(4).putInt(value==null?-1:value.length).array());
                            if(value!=null)sha.update(value);
                        }
                    }
                }
                assert rows==(name.equals("FullData")?1:0);
            }
        }
        return HexFormat.of().formatHex(sha.digest());
    }
    @SuppressWarnings("unchecked")
    static ColumnRenderSource getSource(Method m,LodRenderSection s,long center,EDhDirection dir)throws Exception {
        return ((CompletableFuture<ColumnRenderSource>)m.invoke(s,center,dir)).get(5,TimeUnit.SECONDS);
    }
    static void edges(LodRenderSection section,long pos) throws Exception {
        var read=LodRenderSection.class.getDeclaredMethod("getRenderSourceForPosAsync",long.class,EDhDirection.class);
        read.setAccessible(true);
        long[] cold=new long[31],hot=new long[31];
        var dirs=List.of(EDhDirection.NORTH,EDhDirection.SOUTH,EDhDirection.EAST,EDhDirection.WEST);
        for(int i=-9;i<31;i++){
            EDhDirection dir=dirs.get(i&3);
            long other=DhSectionPos.getAdjacentPos(pos,dir.opposite());
            tree.reloadPos(pos);
            int before=AirTest.reused();
            long t=System.nanoTime();
            try(var original=getSource(read,section,other,dir)) {
                if(i>=0)cold[i]=System.nanoTime()-t;
                assert before==AirTest.reused():"stale edge after reload";
                try(var center=getSource(read,section,pos,null)) {
                    assert !center.isEmpty();
                }
                assert before==AirTest.reused();
                t=System.nanoTime();
                try(var cached=getSource(read,section,other,dir)){
                    if(i>=0)hot[i]=System.nanoTime()-t;
                    assert AirTest.reused()==before+1:"cache bypass "+dir+" layers="+original.verticalDataCount;
                    assert cached!=original && cached.renderDataContainer!=original.renderDataContainer;
                    assert cached.yOffset==original.yOffset && cached.verticalDataCount==original.verticalDataCount;
                    int cells=0;
                    for(int x=0;x<64;x++)for(int z=0;z<64;z++) {
                        boolean relevant=switch(dir){
                            case NORTH -> z==63;
                            case SOUTH -> z==0;
                            case EAST -> x==0;
                            case WEST -> x==63;
                            default -> false;
                        };
                        if (!relevant)continue;
                        for(int layer=0;layer<cached.verticalDataCount;layer++){
                            long a=original.getDataPoint(x,z,layer),b=cached.getDataPoint(x,z,layer);
                            assert a==b:dir+" at "+x+","+z+","+layer+" "+a+" != "+b;
                            if(a!=0)cells++;
                        }
                    }
                    assert cells>0:dir;
                }
            }
        }
        Arrays.sort(cold);Arrays.sort(hot);
        System.out.printf(Locale.ROOT,"PASS native neighbour reload and detached reuse, 31 pairs %.3f -> %.3f ms %.2fx%n",
                cold[15]/1e6,hot[15]/1e6,(double)cold[15]/hot[15]);
        tree.reloadPos(pos);
    }
    static void test() throws Exception {
        var update=LodQuadTree.class.getDeclaredMethod("updateDetailLevelVariables");
        update.setAccessible(true);update.invoke(tree);
        LodRenderer.INSTANCE.quadIBO=new QuadElementBuffer();
        LodRenderer.INSTANCE.quadIBO.reserve(16384);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D,glGenTextures());
        int[] light=new int[256];Arrays.fill(light,-1);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,16,16,0,GL_RGBA,GL_UNSIGNED_BYTE,light);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
        long pos=key(4);
        database(pos);
        String before=digest();
        var s=new LodRenderSection(pos,tree,client,db,new AtomicInteger());
        assert s.uploadRenderDataToGpuAsync();
        await(s,null);
        capture="baseline";
        int baseline=draw(s);
        assert baseline==0x3080ff;
        var blueBuffer=s.bufferContainer;
        if(Boolean.getBoolean("air.production")){
            AirTest.tick(world);
            edges(s,pos);
            var unserved=new LodRenderSection(key(-4),tree,client,db,new AtomicInteger());
            AirTest.order(world,tree,s,unserved);
            unserved.close();
            // One fully authoritative border is sufficient for an adjacency request; the
            // rest of the centre must still come from DH. Check no interior cells leaked.
            for(int z=0;z<4;z++) AirTest.chunk(19,z);
            var read=LodRenderSection.class.getDeclaredMethod("getRenderSourceForPosAsync",long.class,EDhDirection.class);
            read.setAccessible(true);
            try(var edge=getSource(read,s,key(5),EDhDirection.WEST)) {
                for (int z=0;z<64;z++) {
                    assert edge.getDataPoint(63,z,0)!=0;
                    assert edge.getDataPoint(62,z,0)==0;
                }
            }
            AirTest.confirmEdge();
            for(int x=16;x<=19;x++)for(int z=0;z<4;z++)if(x!=16 || z!=0)AirTest.chunk(x,z);
            capture="partial";
            assert s.uploadRenderDataToGpuAsync();
            await(s,blueBuffer);
            assert draw(s)==0xff3030;
            Object partial=s.bufferContainer;
            AirTest.chunk(16,0);
            capture="temporary";
            assert s.uploadRenderDataToGpuAsync();
            await(s,partial);
            assert draw(s)==0xff3030;
            AirTest.check();
            var behind=new LodRenderSection(key(-4),tree,client,db,new AtomicInteger());
            AirTest.order(world,tree,s,behind);
            behind.close();
            Object supplied=s.bufferContainer;
            AirTest.tick(new Object());
            capture="restored";
            assert s.uploadRenderDataToGpuAsync();
            await(s,supplied);
            assert draw(s)==baseline;
            assert before.equals(digest());
            s.close();
            System.out.println("PASS woven production mixins, partial, full, world switch, DB unchanged");
            return;
        }
        prepare(pos,0xffff3030);
        inputs.clear();
        assert s.uploadRenderDataToGpuAsync();
        await(s,blueBuffer);
        Set<Long> expected=new HashSet<>(List.of(pos));
        for(var dir:EDhDirection.CARDINAL_COMPASS)expected.add(DhSectionPos.getAdjacentPos(pos,dir));
        assert inputs.size()==5 && expected.equals(new HashSet<>(inputs));
        assert before.equals(digest());
        int red=draw(s);
        assert red==0xff3030;
        // One neighbor missing in RAM: DH falls through for that neighbor only.
        long missing=DhSectionPos.getAdjacentPos(pos,EDhDirection.WEST);
        ready.remove(missing);
        inputs.clear();
        Object mixed=s.bufferContainer;
        assert s.uploadRenderDataToGpuAsync();
        await(s,mixed);
        assert inputs.size()==4 && !inputs.contains(missing);
        assert draw(s)==0xff3030;
        System.out.println("PASS mixed source (four hits, one DH fallback)");
        ready.clear();
        Object old=s.bufferContainer;
        assert s.uploadRenderDataToGpuAsync();
        await(s,old);
        assert draw(s)==baseline;
        assert before.equals(digest());
        System.out.println("PASS database -> addon -> database "+before);
        s.close();
        queue(0,0,true,-2);
        queue(1,0,true,5);
        queue(-1,0,true,-2);
        queue(0,1,true,0);
        queue(1,0,false,-2);
        emptyPlace();
        nativeTree(pos);
        assert before.equals(digest());
        ThreadPoolUtil.getCleanupExecutor().submit(()->{}).get(5,TimeUnit.SECONDS);
        GLProxy.runRenderThreadTasks();
        assert before.equals(digest());
        System.out.println("PASS final four-table digest "+before);
        db.close();
    }
}
