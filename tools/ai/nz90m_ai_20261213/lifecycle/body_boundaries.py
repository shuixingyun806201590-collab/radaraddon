"""Explicit TAOV/VS/sibling observations; Minecraft BlockState, Direction, NBT and coordinates stay native."""
BOUNDARIES = {
    'com.yourname.radaraddon.RadarAddonMod': 'public static final org.slf4j.Logger LOGGER=com.mojang.logging.LogUtils.getLogger();',
    'com.verr1.taov.mixinduck.ICannonAccess': '',
    'com.yourname.radaraddon.ai.ground.GroundRcwsGun': 'public static net.minecraft.core.BlockPos find(net.minecraft.server.level.ServerLevel l,long id){return null;}',
    'com.yourname.radaraddon.ai.ground.GroundTacCrew': 'public static final double MASS_DEADLINE=.3;',
    'com.yourname.radaraddon.munitions.AiCombatMass': 'public static void clear(long id){}public static void noteHpSpan(long id,double hp){}',
    'com.yourname.radaraddon.blueprint.BlueprintBlockNbt': 'public static net.minecraft.core.BlockPos toShipyardPos(Object ship,net.minecraft.core.BlockPos center,net.minecraft.core.BlockPos p){return p;}',
    'com.yourname.radaraddon.vs2.VS2ReflectionHelper': 'public static net.minecraft.server.level.ServerLevel resolveShipyardLevel(Object ship,net.minecraft.server.level.ServerLevel l){return l;}',
    'com.yourname.radaraddon.vs2.VS2ShipOps': 'public static Object createShipWithBlocks(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,java.util.List<net.minecraft.core.BlockPos> a){throw new AssertionError("World construction outside test scope");}public static void renameShip(Object s,String n){}',
    'com.yourname.radaraddon.vs2.VsPhysics': '''public static Object shipById(net.minecraft.server.level.ServerLevel l,long id){return null;}
       public static long shipId(Object ship){return 1;}public static net.minecraft.world.phys.Vec3 worldPos(Object ship){return net.minecraft.world.phys.Vec3.ZERO;}
       public static void teleportPose(net.minecraft.server.level.ServerLevel l,Object ship,net.minecraft.world.phys.Vec3 p,org.joml.Quaterniond q){}
       public static net.minecraft.world.phys.AABB localBounds(Object ship){return null;}''',
    'com.yourname.radaraddon.world.ExistingBlockEntities': 'public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return null;}',
    'com.yourname.radaraddon.ai.ground.body.GroundTurretProbe': 'public static boolean gunMounted(com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity be){return false;}public static String[] explain(GroundTankBuild b,net.minecraft.server.level.ServerLevel l){return new String[]{"missing", "test observation"};}',
    'com.yourname.radaraddon.ai.ground.body.GroundTurretWhy': 'public static final String GUN_MISSING="missing";public static String text(String s){return s;}',
    'com.yourname.radaraddon.ai.ground.body.GroundTaovSpawn': '''public static final String T72="radaraddon:t72";public static String key="radaraddon:n90m";public static boolean known=true;
       public static String keyFor(String model){return key;}public static boolean available(String value){return known;}
       public static String spawn(net.minecraft.server.level.ServerLevel l,String key,net.minecraft.world.phys.Vec3 p,long[] id){throw new AssertionError("TAOV spawning outside test scope");}''',
    'com.yourname.radaraddon.ai.ground.body.GroundTaovTurret': '''public static boolean assembled;public static String error;public static RuntimeException failure;
       public static double inertiaMass(Object s){return 1000;}public static String rebaseline(net.minecraft.server.level.ServerLevel l,Object s,double m){return "1000";}
       public static boolean isAssembled(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return assembled;}
       public static String bringUp(net.minecraft.server.level.ServerLevel l,Object s,net.minecraft.core.BlockPos p,long id){if(failure!=null)throw failure;return error;}''',
    'com.yourname.radaraddon.ai.ground.body.GroundTurretGraft': 'public static boolean present;public static int calls;public static boolean gunPresent(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return present;}public static String graft(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){calls++;return "fixture turret";}',
    'com.yourname.radaraddon.arena.TaovAiBridge': 'public static boolean pooled(long id){return false;}',
    'com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat': '''public static int callbacks;public static long forgot,lastShip;public static boolean success;public static net.minecraft.server.level.ServerLevel lastWorld;public static net.minecraft.core.BlockPos lastPos;
       public static void buildFinished(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.core.BlockPos p,boolean ok){callbacks++;lastWorld=l;lastShip=id;lastPos=p;success=ok;}public static void forget(long id){forgot=id;}''',
    'com.yourname.radaraddon.ai.ground.ifv.GroundIfvCombat': 'public static void buildFinished(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.core.BlockPos p,boolean ok){}public static void forget(long id){}',
    'com.yourname.radaraddon.ai.ground.GroundTacTest': 'public static boolean forget(long id){return false;}',
    'com.yourname.radaraddon.ai.ground.GroundCrewHits': 'public static void forget(long id){}',
    'com.yourname.radaraddon.ai.ground.gun.GroundTurretArmor': 'public static void forget(long id){}',
    'com.yourname.radaraddon.ai.ground.gun.GroundGunRegistry': 'public static void forget(long id){}',
    'com.yourname.radaraddon.vehicle.wheel.TrackRowWatch': 'public static void forget(long id){}',
    'com.yourname.radaraddon.vehicle.wheel.TrackCrushQueue': 'public static void forget(long id){}',
    'com.yourname.radaraddon.ai.ground.GroundNavGoto': 'public static void stop(long id){}',
    'com.yourname.radaraddon.ai.ground.GroundPilots': 'public static void forget(long id){}',
}

def write(root):
    out=[]
    for full, body in BOUNDARIES.items():
        package,name=full.rsplit('.',1)
        p=root/(full.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
        kind='interface' if name=='ICannonAccess' else 'class'
        p.write_text('package '+package+'; public '+kind+' '+name+' {'+body+'}\n');out.append(p)
    for full,body in {
        'org.jetbrains.annotations.Nullable': 'public @interface Nullable {}',
        'com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity': '''public class OrdinanceTelBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity implements com.verr1.taov.mixinduck.ICannonAccess {
          public OrdinanceTelBlockEntity(){super(null,net.minecraft.core.BlockPos.ZERO,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
          public boolean taov$isAssembled(){return false;}public void assemble(){}
        }''',
        'com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity': '''public class GroundCoreBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
          public GroundCoreBlockEntity(){super(null,net.minecraft.core.BlockPos.ZERO,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
        }''',
        'com.simibubi.create.content.contraptions.glue.SuperGlueEntity': '''public class SuperGlueEntity extends net.minecraft.world.entity.Entity {
          public SuperGlueEntity(net.minecraft.world.level.Level l,net.minecraft.world.phys.AABB b){super(null,l);}
          protected void defineSynchedData(){}protected void readAdditionalSaveData(net.minecraft.nbt.CompoundTag t){}protected void addAdditionalSaveData(net.minecraft.nbt.CompoundTag t){}
        }''',
    }.items():
        package,name=full.rsplit('.',1);p=root/(full.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
        p.write_text('package '+package+'; '+body+'\n');out.append(p)
    return out
