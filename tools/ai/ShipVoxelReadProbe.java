import java.util.List;
import org.joml.Vector3i;
import org.joml.primitives.AABBi;
import org.valkyrienskies.physics_api.*;
import org.valkyrienskies.physics_api.voxel.*;
import org.valkyrienskies.physics_api.voxel.updates.DenseVoxelShapeUpdate;
import org.valkyrienskies.physics_api_krunch.KrunchBootstrap;
import org.valkyrienskies.physics_api_krunch.voxel.KrunchVoxelChunk16;
import org.valkyrienskies.core.impl.collision.Lod1SolidShapeUtils;

/** Native 2.3 feasibility only: no Minecraft world, no claim of unloaded game-ship readiness. */
public final class ShipVoxelReadProbe {
 public static void main(String[] args) throws Exception {
  KrunchBootstrap.INSTANCE.loadNativeBinariesTesting("KrunchJni64");
  var f=KrunchBootstrap.INSTANCE.getKrunchFactories();
  var buf=f.getVsByteBufferFactory().createVSByteBuffer(16*1024*1024);
  var registry=f.getLod1BlockRegistryFactory().createLod1BlockRegistry(buf);
  var cube=Lod1SolidShapeUtils.INSTANCE.generateShapeFromBoxes(List.of(LodBlockBoundingBox.Companion.createFullVSBoundingBox()));
  registry.registerLod1SolidBlockState(new Lod1SolidBlockState(cube,0f,.5f,1f,1),buf);
  registry.registerLod1BlockState(1,0,1);
  var shape=f.getCollisionShapeFactory().makeVoxelShapeReference(new Vector3i(0),new Vector3i(15),new AABBi(0,0,0,15,15,15),registry);
  var chunk=f.getVoxelChunk16Factory().createEmptyVoxelChunk16(registry);
  var update=new DenseVoxelShapeUpdate(0,0,0,new int[4096]);
  update.setVoxel(3,4,5,1);chunk.queueUpdate(update);chunk.bakeChunk(buf);shape.insertChunk(0,0,0,chunk);shape.bakeVoxelShape();
  int checks=0;
  for(int pass=0;pass<100;pass++) {
   try(var copy=shape.copyVoxel16Chunk(0,0,0)) {
    var read=(KrunchVoxelChunk16)copy;
    for(int x=0;x<16;x++)for(int y=0;y<16;y++)for(int z=0;z<16;z++) {
     int want=x==3&&y==4&&z==5?1:0;
     if(read.getLod1SolidBlockStateId(x,y,z)!=want)throw new AssertionError("voxel mismatch");checks++;
    }
   }
  }
  var decoded=registry.getLod1SolidBlockState(1,buf);
  if(!(decoded.getCollisionShape() instanceof Lod1SolidBoxesCollisionShape boxes)||boxes.getSolidBoxes().isEmpty())throw new AssertionError("missing boxes");
  System.out.println("PASS native copied-voxel checks="+checks+" solidBoxes="+boxes.getSolidBoxes().size()+" negativeBoxes="+boxes.getNegativeBoxes().size());
  System.out.println("LIMIT: source was resident; unloaded Minecraft ship and physics callback lifetime not tested.");
  var hit=com.yourname.radaraddon.vs2.NativeVoxelRay.trace(shape,.5,4.5,5.5,10.5,4.5,5.5);
  if(!hit.hit()||hit.x()!=3||Math.abs(hit.fraction()-.25)>1e-12)throw new AssertionError("native ray hit "+hit);
  var reverse=com.yourname.radaraddon.vs2.NativeVoxelRay.trace(shape,10.5,4.5,5.5,.5,4.5,5.5);
  if(!reverse.hit()||Math.abs(reverse.fraction()-.65)>1e-12)throw new AssertionError("native reverse "+reverse);
  var air=com.yourname.radaraddon.vs2.NativeVoxelRay.trace(shape,.5,6.5,5.5,10.5,6.5,5.5);
  if(!air.complete()||air.hit())throw new AssertionError("native air "+air);
  shape.setVoxelTerrainFullyLoaded(false);
  if(com.yourname.radaraddon.vs2.NativeVoxelRay.trace(shape,16.5,4.5,5.5,17.5,4.5,5.5).complete())throw new AssertionError("unknown treated as air");
  shape.setVoxelTerrainFullyLoaded(true);
  if(com.yourname.radaraddon.vs2.NativeVoxelRay.trace(shape,.5,6.5,5.5,255.5,6.5,5.5).complete())throw new AssertionError("budget ignored");
  for(int pass=0;pass<100;pass++)if(!com.yourname.radaraddon.vs2.NativeVoxelRay.trace(shape,.5,4.5,5.5,10.5,4.5,5.5).hit())throw new AssertionError("repeat read");
  System.out.println("PASS native ray: exact face, reverse, air, unknown, budget and 100 repeated closed-copy reads");
  var slab=Lod1SolidShapeUtils.INSTANCE.generateShapeFromBoxes(List.of(LodBlockBoundingBox.Companion.createVSBoundingBox((byte)0,(byte)0,(byte)0,(byte)15,(byte)7,(byte)15)));
  registry.registerLod1SolidBlockState(new Lod1SolidBlockState(slab,0f,.5f,1f,2),buf);registry.registerLod1BlockState(2,0,2);
  var replacement=f.getVoxelChunk16Factory().createEmptyVoxelChunk16(registry);
  var patch=new DenseVoxelShapeUpdate(0,0,0,new int[4096]);patch.setVoxel(3,4,5,1);patch.setVoxel(8,4,5,2);
  replacement.queueUpdate(patch);replacement.bakeChunk(buf);
  var old=shape.insertChunkReturnOld(0,0,0,replacement);if(old!=null)old.close();shape.bakeVoxelShape();
  var above=com.yourname.radaraddon.vs2.NativeVoxelRay.trace(shape,6.5,4.75,5.5,10.5,4.75,5.5);
  var below=com.yourname.radaraddon.vs2.NativeVoxelRay.trace(shape,6.5,4.25,5.5,10.5,4.25,5.5);
  if(above.hit()||!above.complete()||!below.hit()||Math.abs(below.fraction()-.375)>1e-12)throw new AssertionError("native slab bounds");
  System.out.println("PASS native half-slab: empty upper half and exact lower-half entry");
  shape.close();registry.close();
 }
}
