"""Compile-only external declarations; never imported by production or behavior tests."""
from pathlib import Path
import hashlib,json,re,subprocess

PREFIX='com.yourname.radaraddon.'
MANUAL={
'RadarAddonMod':'''public class RadarAddonMod { public static final String MOD_ID="radaraddon";
 public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("api");
 public static java.util.function.Supplier<net.minecraft.world.level.block.entity.BlockEntityType<com.yourname.radaraddon.rcws.RcwsStationBlockEntity>> RCWS_BE;
 public static java.util.function.Supplier<net.minecraft.world.inventory.MenuType<com.yourname.radaraddon.rcws.RcwsStationMenu>> RCWS_MENU; }''',
'bread.MianbaosModernwarfareMod':'''public class MianbaosModernwarfareMod { public static final String MODID="radaraddon";
 public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("api");
 public static net.minecraftforge.network.simple.SimpleChannel PACKET_HANDLER;
 public static <T>void addNetworkMessage(Class<T> c,java.util.function.BiConsumer<T,net.minecraft.network.FriendlyByteBuf> encoder,java.util.function.Function<net.minecraft.network.FriendlyByteBuf,T> decoder,java.util.function.BiConsumer<T,java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context>> handler){} }''',
'bread.init.BreadStaticBlocks':'''public class BreadStaticBlocks {public static java.util.List<net.minecraftforge.registries.RegistryObject<net.minecraft.world.level.block.Block>> BLOCKS;}''',
'bread.entity.ShrapnelEntity':'''public class ShrapnelEntity extends net.minecraft.world.entity.projectile.AbstractArrow {
 public ShrapnelEntity(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.projectile.AbstractArrow> t,double x,double y,double z,net.minecraft.world.level.Level l){super(t,x,y,z,l);} protected net.minecraft.world.item.ItemStack getPickupItem(){return null;} }''',
'ActiveMissileIndex':'''public class ActiveMissileIndex {public static void remove(net.minecraft.server.level.ServerLevel l,java.util.UUID id){} }''',
'MissileChaseChunkSupport':'''public class MissileChaseChunkSupport {public static void notifyDestroyed(net.minecraft.server.level.ServerLevel l,int id){} }''',
'IffRegistry':'''public class IffRegistry {public static int clamp(int n){return 0;}public static int get(net.minecraft.world.level.Level l,long id){return 0;} }''',
'network.RadarAddonNetwork':'''public class RadarAddonNetwork {public static void sendToClient(net.minecraft.server.level.ServerPlayer p,Object m){} }''',
'network.ScreenShakePacket':'''public class ScreenShakePacket {public ScreenShakePacket(float amount,int ticks){} }''',
'network.NetworkGuards':'''public class NetworkGuards {public static final double DEFAULT_BLOCK_RANGE=64;public static boolean isPlayerNear(net.minecraft.world.entity.player.Player p,net.minecraft.world.level.Level l,net.minecraft.core.BlockPos pos,double r){return false;} }''',
'cannon.ModernCannonScopeBind':'''public class ModernCannonScopeBind {public static boolean isRcws(net.minecraft.world.item.ItemStack s){return false;}public static void writeSensitivity(net.minecraft.world.item.ItemStack s,float v){} }''',
'block.entity.ModernCannonScopeBlockEntity':'''public class ModernCannonScopeBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public ModernCannonScopeBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(null,p,s);}public boolean rcws(){return false;}public net.minecraft.core.BlockPos mountPos(){return null;} }''',
'campaign.CampaignSavedData':'''public class CampaignSavedData {public static CampaignSavedData get(net.minecraft.server.level.ServerLevel l){return null;} }''',
'campaign.CampaignIntel':'''public class CampaignIntel {public static boolean exempt(CampaignSavedData d,net.minecraft.server.level.ServerPlayer p){return false;} }''',
'campaign.soldier.SiegeSoldier':'''public abstract class SiegeSoldier extends net.minecraft.world.entity.PathfinderMob {protected SiegeSoldier(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.PathfinderMob> t,net.minecraft.world.level.Level l){super(t,l);} }''',
'guidance.LaserIlluminationIndex':'''public class LaserIlluminationIndex {public static void putPod(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,LaserIlluminationSnap s){}public static void removePod(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){} }''',
'guidance.LaserIlluminationSnap':'''public class LaserIlluminationSnap {public static final int GUN=1;public LaserIlluminationSnap(int a,int b,int code,net.minecraft.world.phys.Vec3 aim,net.minecraft.world.phys.Vec3 eye,java.util.UUID u,net.minecraft.core.BlockPos p,long ship){} }''',
'vs2.WorldShipRayKind':'public enum WorldShipRayKind {MISS,TERRAIN,SHIP}',
'vs2.WorldShipRayHit':'''public record WorldShipRayHit(WorldShipRayKind kind,net.minecraft.world.phys.Vec3 location,long shipId) {public boolean miss(){return false;} }''',
'vs2.WorldShipRayClip':'''public class WorldShipRayClip {public static WorldShipRayHit clip(net.minecraft.world.level.Level l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,long skip){return null;}public static WorldShipRayHit clipShip(net.minecraft.world.level.Level l,long id,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){return null;} }''',
'rcws.HeavyRcwsBlock':'''public class HeavyRcwsBlock extends MgRcwsBlock {public HeavyRcwsBlock(){super();} }''',
'rcws.CannonTurretBlock':'''public class CannonTurretBlock extends MgRcwsBlock {public CannonTurretBlock(){super();} }''',
'rcws.MgRcwsBlock':'''public class MgRcwsBlock extends net.minecraft.world.level.block.Block {
 public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING=net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
 public MgRcwsBlock(){super(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of());} }''',
'bread.network.HeavymachinegunguiButtonMessage':'''public class HeavymachinegunguiButtonMessage {public HeavymachinegunguiButtonMessage(net.minecraft.network.FriendlyByteBuf b){}public static void buffer(HeavymachinegunguiButtonMessage p,net.minecraft.network.FriendlyByteBuf b){}public static void handler(HeavymachinegunguiButtonMessage p,java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context> c){} }''',
}

CREATE={
'com.simibubi.create.content.contraptions.AbstractContraptionEntity':'''public abstract class AbstractContraptionEntity extends net.minecraft.world.entity.Entity {
 public AbstractContraptionEntity(net.minecraft.world.entity.EntityType<?> t,net.minecraft.world.level.Level l){super(t,l);}
 public Contraption getContraption(){return null;}public net.minecraft.world.phys.Vec3 toGlobalVector(net.minecraft.world.phys.Vec3 p,float t){return null;}
 public net.minecraft.world.phys.Vec3 toLocalVector(net.minecraft.world.phys.Vec3 p,float t){return null;}
 public net.minecraft.world.phys.Vec3 getAnchorVec(){return null;}public net.minecraft.world.phys.Vec3 getPrevAnchorVec(){return null;}public float getYawOffset(){return 0;}
 public void setBlock(net.minecraft.core.BlockPos p,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo info){}
 public static class ContraptionRotationState {public float xRotation,yRotation,zRotation;}
 }''',
'com.simibubi.create.content.contraptions.Contraption':'''public abstract class Contraption {
 public net.minecraft.core.BlockPos anchor;public net.minecraft.world.phys.AABB bounds;public boolean deferInvalidate,disassembled;
 public java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> presentBlockEntities;
 public java.util.List<net.minecraft.world.level.block.entity.BlockEntity> specialRenderedBlockEntities;
 public java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo> getBlocks(){return null;}
 public ContraptionWorld getContraptionWorld(){return null;}
 }''',
'com.simibubi.create.content.contraptions.ContraptionWorld':'''public abstract class ContraptionWorld implements net.minecraft.world.level.BlockGetter {}''',
'com.simibubi.create.content.contraptions.MountedStorage':'''public class MountedStorage {public boolean isValid(){return false;}public net.minecraftforge.items.IItemHandlerModifiable getItemHandler(){return null;} }''',
'com.simibubi.create.content.contraptions.MountedStorageManager':'''public class MountedStorageManager {public void createHandlers(){} }''',
'com.simibubi.create.content.contraptions.StructureTransform':'''public class StructureTransform {public StructureTransform(net.minecraft.core.BlockPos p,float x,float y,float z){} }''',
'com.simibubi.create.content.contraptions.BlockMovementChecks':'''public class BlockMovementChecks {public enum CheckResult {SUCCESS,FAIL,PASS}
 public interface MovementNecessaryCheck {CheckResult isMovementNecessary(net.minecraft.world.level.block.state.BlockState s,net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p);}
 public static void registerMovementNecessaryCheck(MovementNecessaryCheck c){} }''',
'com.simibubi.create.foundation.utility.VecHelper':'''public class VecHelper {public static net.minecraft.world.phys.Vec3 rotate(net.minecraft.world.phys.Vec3 p,double d,net.minecraft.core.Direction.Axis a){return null;} }''',
'com.simibubi.create.foundation.utility.Pair':'''public class Pair<F,S> {protected Pair(F f,S s){}public F getFirst(){return null;}public S getSecond(){return null;} }''',
'com.simibubi.create.foundation.utility.Couple':'''public class Couple<T> extends Pair<T,T> implements Iterable<T> {protected Couple(T f,T s){super(f,s);}public java.util.Iterator<T> iterator(){return null;} }''',
'com.simibubi.create.content.contraptions.ContraptionHandlerClient':'''public class ContraptionHandlerClient {
 public static com.simibubi.create.foundation.utility.Couple<net.minecraft.world.phys.Vec3> getRayInputs(net.minecraft.client.player.LocalPlayer p){return null;}
 public static net.minecraft.world.phys.BlockHitResult rayTraceContraption(net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,AbstractContraptionEntity e){return null;} }''',
'com.simibubi.create.content.contraptions.sync.ContraptionInteractionPacket':'public class ContraptionInteractionPacket {}',
'rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile':'''public abstract class AbstractCannonProjectile extends net.minecraft.world.entity.projectile.Projectile {
 protected AbstractCannonProjectile(net.minecraft.world.entity.EntityType<? extends AbstractCannonProjectile> t,net.minecraft.world.level.Level l){super(t,l);} }''',
'rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile':'''public abstract class AbstractAutocannonProjectile extends rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile {
 protected AbstractAutocannonProjectile(net.minecraft.world.entity.EntityType<? extends AbstractAutocannonProjectile> t,net.minecraft.world.level.Level l){super(t,l);}
 public void setLifetime(int ticks){}public void setTracer(boolean on){} }''',
}

MANUAL.pop('rcws.MgRcwsBlock')
MANUAL.pop('rcws.HeavyRcwsBlock')
for name in ['vs2.WorldShipRayKind','vs2.WorldShipRayHit','vs2.WorldShipRayClip']:MANUAL.pop(name)
MANUAL['turret.TurretRingBlockEntity']='public class TurretRingBlockEntity {}'
for name in ['GroundNavMap','GroundNavRules']:MANUAL['ai.ground.nav.'+name]='public class '+name+' {}'
for name in ['AirborneRadarBlockEntity','AirborneFcrBlockEntity']:
    MANUAL['block.entity.'+name]='public class '+name+' extends net.minecraft.world.level.block.entity.BlockEntity {public '+name+'(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(null,p,s);} }'
MANUAL['bread.rpg.BreadRpgReloadPacket']='public class BreadRpgReloadPacket {public static void register(){} }'
for name in ['RequestEnterCannonTurretPacket']:
    MANUAL['network.'+name]='public class '+name+' {public static void encode('+name+' p,net.minecraft.network.FriendlyByteBuf b){} public static '+name+' decode(net.minecraft.network.FriendlyByteBuf b){return null;}public static void handle('+name+' p,java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context> c){} }'

def write(build,base,production,java,call,reuse):
    root=build/'facades';generated=[];origins=[];extracts=[];jobs=[]
    text='\n'.join(p.read_text() for p in production)
    import screen_methods
    screen,extracts=screen_methods.write(build,base,java,call)
    generated.append(screen);text+='\n'+screen.read_text()
    origins.append({'class':PREFIX+'client.screen.RcwsStationScreen','origin':'Ten exact production methods, remaining unchanged screen declarations as explicit context boundary'})
    identifiers=build/'identifiers.txt';identifiers.write_text('\n'.join(sorted(set(re.findall(r'\b[A-Za-z_$][\w$]*\b',text)))))
    def names_for(simple):
        picked={
          'GroundNavPilot':['map','rules','mode','__no_constructors'],
          'GroundGunEntry':['gunnery','__no_constructors'],
          'GroundGunnery':['__no_constructors'],
          'GroundGunRegistry':['external'],
          'GroundTactician':['memory','order','rules','planner','missiles','tick','msPerTick'],
          'GroundRcwsGun':['hullHeading','ammo','missiles','blockReason'],
        }
        if simple in picked:
            p=build/(simple+'-members.txt');p.write_text('\n'.join(picked[simple]));return p
        if simple not in ['CrewGun','TurretFrames','TurretSignals','VS2ReflectionHelper','VsPhysics','ExistingBlockEntities','IncomingMunitionFilter',
                          'RcwsCues','RcwsFeel','RcwsKeys','RcwsText','RcwsHudPaint','RcwsFeedCapture',
                          'VsShipCache','RcwsRoundBook','DsShotReceipts','RcwsFireFx','RcwsGuns','RcwsShellFlight',
                          'HitSfxProbe','HitSfxService','ShipAnchor']:
            return identifiers
        p=build/(simple+'-members.txt');p.write_text('\n'.join(sorted(set(re.findall(r'\b'+simple+r'\.(\w+)',text)))))
        return p
    def emit(name,body,origin='Manual declaration of unrelated project registration/service boundary'):
        p=root/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
        p.write_text('package '+name.rsplit('.',1)[0]+';\n'+body+'\n');generated.append(p)
        origins.append({'class':name,'origin':origin})
    for n,b in MANUAL.items():emit(PREFIX+n,b)
    for n,b in CREATE.items():emit(n,b,'Unavailable Create 0.5.1.j / CBC 5.8.3 binary: source-derived declarations only')
    for pkg in ['javax.annotation','org.jetbrains.annotations']:
        for name in ['Nullable','NotNull']:
            emit(pkg+'.'+name,'@java.lang.annotation.Target({java.lang.annotation.ElementType.METHOD,java.lang.annotation.ElementType.PARAMETER,java.lang.annotation.ElementType.FIELD,java.lang.annotation.ElementType.TYPE_USE}) public @interface '+name+' {}','Annotation declaration only')
    def registry(simple,typ):
        names=sorted(set(re.findall(simple+r'\.([A-Z][A-Z_0-9]*)',text)))
        emit(PREFIX+'bread.init.'+simple,'public class '+simple+' {'+'\n'.join('public static java.util.function.Supplier<'+typ+'> '+n+';' for n in names)+'}')
    registry('MianbaosModernwarfareModItems','net.minecraft.world.item.Item')
    registry('MianbaosModernwarfareModBlocks','net.minecraft.world.level.block.Block')
    registry('MianbaosModernwarfareModParticleTypes','net.minecraft.core.particles.SimpleParticleType')
    registry('MianbaosModernwarfareModSounds','net.minecraft.sounds.SoundEvent')
    registry('MianbaosModernwarfareModBlockEntities','net.minecraft.world.level.block.entity.BlockEntityType<?>')
    registry('MianbaosModernwarfareModMenus','net.minecraft.world.inventory.MenuType<?>')
    emit(PREFIX+'bread.init.MianbaosModernwarfareModEntities','''public class MianbaosModernwarfareModEntities {
 public static java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.yourname.radaraddon.bread.entity.ShrapnelEntity>> SHRAPNEL;
 public static java.util.function.Supplier<net.minecraft.world.entity.EntityType<com.yourname.radaraddon.bread.entity.BreadHmgSeatEntity>> BREAD_HMG_SEAT; }''')
    # Parsed from the immutable source reference. Bodies are intentionally replaced, never executed.
    refdir=Path(__file__).resolve().parent/'reference'
    prodnames={p.stem for p in production}
    for ref in sorted(refdir.glob('*.java.json')):
        data=json.loads(ref.read_text());source=data['content'];b=source.encode()
        blob=hashlib.sha1(('blob '+str(len(b))+'\0').encode()+b).hexdigest()
        # Some connector snapshots append a newline. Validate the exact blob, not a silently edited source.
        if blob!=data['sha'] and source.endswith('\n'):
            b=source[:-1].encode()
            if hashlib.sha1(('blob '+str(len(b))+'\0').encode()+b).hexdigest()==data['sha']:source=source[:-1]
            else:raise RuntimeError('Reference blob mismatch '+str(ref))
        name=Path(data['path']).stem
        if name in prodnames:continue
        fq=re.search(r'package\s+([\w.]+);',source).group(1)+'.'+name
        if fq.removeprefix(PREFIX) in MANUAL:continue
        src=build/'references'/Path(data['path']).name;src.write_text(source)
        p=root/(fq.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
        jobs.append([src,p,names_for(name)])
        generated.append(p);origins.append({'class':fq,'source':data['path'],'ref':data.get('ref'),'gitBlobSha':data['sha'],'signatureExtraction':'JDK parser; method bodies removed'})
    for rel in ['vs2/VS2ReflectionHelper.java','vs2/VsPhysics.java','ai/ground/GroundRcwsGun.java','ai/ground/GroundTacSight.java','ai/ground/gun/GroundGunEntry.java',
                'linecharge/LineChargeLevelWorld.java','linecharge/LineChargeLauncherItem.java','linecharge/LineChargeAmmoItem.java',
                'linecharge/client/Ur77Model.java']:
        src=base/rel;fq=PREFIX+rel[:-5].replace('/','.');p=root/(fq.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
        jobs.append([src,p,names_for(src.stem)]);generated.append(p)
        origins.append({'class':fq,'source':'src/main/java/com/yourname/radaraddon/'+rel,'sha256':hashlib.sha256(src.read_bytes()).hexdigest(),'signatureExtraction':'JDK parser; method bodies removed'})
    manifest=build/'signature-jobs.tsv';manifest.write_text('\n'.join('\t'.join(map(str,j)) for j in jobs))
    call([java,'-cp',build/'generator','SignatureSources','--batch',manifest])
    # This wildcard was used only by the removed implementation; the declared API uses ServerLevel and UUID.
    receipts=root/'com/yourname/radaraddon/deadlystrike/DsShotReceipts.java'
    if receipts.exists():
        receipts.write_text(receipts.read_text().replace('import com.yourname.radaraddon.deadlystrike.learn.*;\n',''))
        for origin in origins:
            if origin['class']==PREFIX+'deadlystrike.DsShotReceipts':
                origin['unusedImplementationImportOmitted']='com.yourname.radaraddon.deadlystrike.learn.*'
    return generated,origins,extracts
