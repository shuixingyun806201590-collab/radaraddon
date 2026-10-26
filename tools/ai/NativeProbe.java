import org.joml.*;
import org.joml.primitives.*;
import org.valkyrienskies.physics_api.*;
import org.valkyrienskies.physics_api.voxel.*;
import org.valkyrienskies.physics_api.voxel.updates.*;
import org.valkyrienskies.physics_api_krunch.*;
import org.valkyrienskies.core.impl.collision.Lod1SolidShapeUtils;
import java.util.*;

public class NativeProbe {
 static VSPhysicsFactories factories;
 static VSByteBuffer buf;
 static Lod1BlockRegistry registry;
 static PhysicsWorldReference world;
 static int lod, width, height, length;
 static boolean hollow; static double angle; static int switchLod=-1; static KrunchPhysicsWorldSettings settings;
 static final int SUBSTEPS=16;
 static final double DT=0.025;
 static final Vector3d ZERO=new Vector3d();
 static VoxelShapeReference voxel() throws Exception {
   VoxelShapeReference s=factories.getCollisionShapeFactory().makeVoxelShapeReference(new Vector3i(0),new Vector3i(width-1,height-1,length-1),new AABBi(0,0,0,63,63,255),registry);
   for(int cx=0;cx<(width+15)/16;cx++) for(int cy=0;cy<(height+15)/16;cy++) for(int cz=0;cz<(length+15)/16;cz++) {
     var chunk=factories.getVoxelChunk16Factory().createEmptyVoxelChunk16(registry);
     var update=new DenseVoxelShapeUpdate(cx,cy,cz,new int[4096]);
     for(int x=0;x<16;x++) for(int y=0;y<16;y++) for(int z=0;z<16;z++) if(cx*16+x<width && cy*16+y<height && cz*16+z<length) { int gx=cx*16+x,gy=cy*16+y,gz=cz*16+z; if(!hollow || gx==0 ||gy==0 ||gz==0 ||gx==width-1 ||gy==height-1 ||gz==length-1) update.setVoxel(x,y,z,1); }
     chunk.queueUpdate(update); chunk.bakeChunk(buf); s.insertChunk(cx,cy,cz,chunk);
   }
   s.setVoxelTerrainFullyLoaded(true); s.bakeVoxelShape();
   return s;
 }
 static PhysicsBodyReference<?> body(boolean voxel, double x, double vx, double yaw) throws Exception {
   CollisionShapeReference s=voxel ? voxel() : factories.getCollisionShapeFactory().makeBoxShapeReference(new Vector3d(width/2.0,height/2.0,length/2.0));
   var b=world.createRigidBody(s);
   double mass=width*height*length;
   b.setInertiaData(new PhysicsBodyInertiaData(1.0/mass,new Matrix3d().scaling(12/(mass*(height*height+length*length)),12/(mass*(width*width+length*length)),12/(mass*(width*width+height*height)))));
   b.setCollisionShapeOffset(voxel ? new Vector3d(-width/2.0,-height/2.0,-length/2.0) : new Vector3d());
   b.setCollisionShapeScaling(1); b.setStatic(false); b.setDoFluidDrag(false); b.setBuoyantFactor(0);
   b.setRestitutionCoefficient(0); b.setDynamicFrictionCoefficient(0.5); b.setStaticFrictionCoefficient(0.5);
   b.setPoseVel(new PoseVel(new Vector3d(x,0,0),new Quaterniond().rotateY(yaw),new Vector3d(vx,0,0),new Vector3d()));
   return b;
 }
 static void step() throws Exception {
   var islands=world.preStep(ZERO,DT);
   for(var island:islands) { island.preStep(ZERO,DT); for(int sub=0;sub<SUBSTEPS;sub++) island.subStep(ZERO,DT/SUBSTEPS,(double)sub/SUBSTEPS); island.postStep(); }
   world.postStep();
 }
 public static void main(String[] args) throws Exception {
   lod=Integer.parseInt(args[0]); width=Integer.parseInt(args[1]); height=Integer.parseInt(args[2]); length=Integer.parseInt(args[3]); boolean vox=args.length<5 || !args[4].equals("box"); hollow=args.length>4 && args[4].equals("hollow"); angle=args.length>5?java.lang.Math.toRadians(Double.parseDouble(args[5])):0; switchLod=args.length>6?Integer.parseInt(args[6]):-1;
   KrunchBootstrap.INSTANCE.loadNativeBinariesTesting("KrunchJni64");
   factories=KrunchBootstrap.INSTANCE.getKrunchFactories(); buf=factories.getVsByteBufferFactory().createVSByteBuffer(16*1024*1024);
   registry=factories.getLod1BlockRegistryFactory().createLod1BlockRegistry(buf);
   var cube=Lod1SolidShapeUtils.INSTANCE.generateShapeFromBoxes(List.of(LodBlockBoundingBox.Companion.createFullVSBoundingBox()));
   registry.registerLod1SolidBlockState(new Lod1SolidBlockState(cube,0f,0.5f,1f,1),buf); registry.registerLod1BlockState(1,0,1);
   world=KrunchBootstrap.INSTANCE.createKrunchPhysicsWorld();
   settings=new KrunchPhysicsWorldSettings(); settings.setSubSteps(SUBSTEPS); settings.setIterations(4); settings.setSolverType(SolverType.GAUSS_SEIDEL); settings.setMaxDePenetrationSpeed(5); settings.setMaxVoxelShapeCollisionPoints(lod);
   KrunchBootstrap.INSTANCE.setKrunchSettings(world,settings);
   var a=body(vox,-width/2.0-1,2,0); var b=body(vox,(width*java.lang.Math.cos(angle)+length*java.lang.Math.sin(angle))/2.0+1,-2,angle);
   System.out.printf(Locale.ROOT,"start lod=%d dims=%dx%dx%d type=%s mask=%d aabb=%s%n",lod,width,height,length,vox?"voxel":"box",a.getCollisionMask(),a.getAABB(new AABBd()));
   long t=System.nanoTime(); double minSep=1e9; int frozenAt=-1; double initialAx=a.getPoseVel().getPos().x();
   for(int i=0;i<400;i++) { if(i==200 && switchLod>=0) { settings.setMaxVoxelShapeCollisionPoints(switchLod); KrunchBootstrap.INSTANCE.setKrunchSettings(world,settings); } if(i>=200) { double m=width*height*length; a.addInvariantForceToNextPhysTick(new Vector3d(-m,0,0)); b.addInvariantForceToNextPhysTick(new Vector3d(m,0,0)); } step(); double sep=b.getPoseVel().getPos().x()-a.getPoseVel().getPos().x(); minSep=java.lang.Math.min(minSep,sep); if(frozenAt<0 && a.getPoseVel().getVel().lengthSquared()==0 && java.lang.Math.abs(a.getPoseVel().getPos().x()-initialAx)<1e-9) frozenAt=i+1; if(i%50==49 ||i==199 ||i==18 ||i==19 ||i==20) System.out.printf(Locale.ROOT,"i=%d sep=%.6f vxA=%.6f vxB=%.6f posA=%s%n",i+1,sep,a.getPoseVel().getVel().x(),b.getPoseVel().getVel().x(),a.getPoseVel().getPos()); }
   System.out.printf(Locale.ROOT,"RESULT lod=%d dims=%dx%dx%d type=%s hollow=%s yaw=%.1f switch=%d minSep=%.6f finalSep=%.6f frozenAt=%d elapsedMs=%.3f%n",lod,width,height,length,vox?"voxel":"box",hollow,java.lang.Math.toDegrees(angle),switchLod,minSep,b.getPoseVel().getPos().x()-a.getPoseVel().getPos().x(),frozenAt,(System.nanoTime()-t)/1e6);
 }
}
