"""Run from repo after compileJava; args: compile classpath (text), game mods, scratch, optional sealed JAR."""
from pathlib import Path
import os, json, sys, tempfile, subprocess as sp
cp_file, mods, scratch, *release = (Path(arg).resolve(strict=True) for arg in sys.argv[1:])
tmp = Path(tempfile.mkdtemp(prefix='peaks-',dir=scratch))
services = tmp / 'META-INF/services'
services.mkdir(parents=True)
for svc in ('IMixinService','IGlobalPropertyService'):
    (services / ('org.spongepowered.asm.service.'+svc)).write_text('ProbeService\n')
targets = {
    'xaero.map.MapLimiter': ('xaero.MixinXaeroVram','radaraddon$vram'),
    'xaero.map.MapProcessor': ('xaero.MixinXaeroFrame','radaraddon$tileCost'),
    'net.minecraft.world.level.storage.LevelStorageSource$LevelStorageAccess': ('perf.MixinLevelMetadataGzip','radaraddon$levelDataSrg' if release else 'radaraddon$levelData'),
    'net.minecraft.world.level.block.entity.BlockEntity': ('vmod.MixinPreviewDirty','radaraddon$previewDirty'),
    'net.minecraft.client.multiplayer.ClientPacketListener': ('client.MixinTracePosition','radaraddon$afterJump'),
    'me.lucko.spark.common.command.modules.SamplerModule': ('client.MixinTraceSparkStop','radaraddon$traceStop'),
    'net.spaceeye.vmod.schematic.SchematicActionsQueue': ('vmod.MixinPlacementQueue','radaraddon$awaitBounds'),
    'net.spaceeye.vmod.schematic.VModShipSchematicV2Kt': ('vmod.MixinPlacementBounds','radaraddon$readyPairs'),
    'com.copycatsplus.copycats.utility.BlockEntityUtils': ('vmod.MixinPreviewRedraw','radaraddon$previewMaterialOnly'),
    'com.copycatsplus.copycats.foundation.copycat.CCCopycatBlockEntity': ('vmod.MixinPreviewCopycat','radaraddon$previewOnly'),
    'net.minecraft.client.renderer.GameRenderer': ('client.MixinWorldRenderWindow','radaraddon$prepare'),
    'net.minecraft.advancements.critereon.LocationPredicate': ('MixinFlightLocationBiome','radaraddon$biome'),
    'net.minecraft.server.level.ServerChunkCache': ('MixinServerChunkCacheRiderNoWait','radaraddon$riderNoWait'),
    'net.minecraft.world.level.Level': ('MixinLevelRiderFluidNoWait','radaraddon$fluidCell'),
    'net.minecraft.world.entity.Entity': ('MixinEntityRiderFluidScope','radaraddon$fluidBody'),
    'net.minecraft.client.multiplayer.ClientLevel': ('client.MixinClientLightBudget','radaraddon$endEntities'),
    'com.mojang.blaze3d.vertex.VertexBuffer': ('client.MixinDynamicVertexUpload','radaraddon$upload'),
    'com.seibel.distanthorizons.core.util.objects.quadTree.QuadTree$QuadTreeNodeIterator': ('dh.MixinDhRootIterator','radaraddon$currentRoot'),
    'net.minecraft.world.level.chunk.storage.ChunkSerializer': ('perf.MixinUniformSectionRead','radaraddon$uniform'),
    'com.seibel.distanthorizons.core.render.glObject.GLProxy': ('dh.MixinDhLazyGlTask','radaraddon$glDeadline'),
    'me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager': ('embeddium.MixinEmbeddiumMeshBudget','radaraddon$beforeRemove'),
    'com.simibubi.create.content.trains.track.TrackBlock': ('create.MixinTrackTickBudget','radaraddon$beforeTrackTick'),
}
base = Path(__file__).resolve().parents[1]/'vs_idle/ProbeService.java'
s = base.read_text()
s = s[:s.index('        for (String suffix')]+'        for (String name: List.of('+','.join(map(json.dumps,targets))+')) {\n'+s[s.index('            String path ='):]
(tmp/'ProbeService.java').write_text(s)
(tmp/'probe.mixins.json').write_text(json.dumps(dict(required=True,minVersion='0.8.5',package='com.yourname.radaraddon.mixin',
    compatibilityLevel='JAVA_17',mixins=[m for m,h in targets.values()])))
jars=[next(mods.glob(x)) for x in ['XaerosWorldMap*.jar','spark-*.jar','VMod-*.jar','copycats-*.jar','DistantHorizons-*.jar','embeddium-*.jar','create-1.20.1-*.jar']]
if release:
    jars[:0]=[release[0],next(Path('build/fg_cache/net/minecraftforge/forge').glob('*47.2.0/*srg.jar')).resolve()]
else:
    jars[:0]=[Path('build/classes/java/main').resolve()]
cp=os.pathsep.join([str(tmp),*map(str,jars),cp_file.read_text().strip()])
sp.run(['javac','-proc:none','-encoding','UTF-8','-cp',cp,'ProbeService.java'],cwd=tmp,check=True)
sp.run(['java','-Xmx512m','-cp',cp,'ProbeService',str(tmp/'woven')],cwd=tmp,check=True)
for name,(_,hook) in targets.items():
    code=sp.check_output(['javap','-c','-p','-classpath',str(tmp/'woven'),name],cwd=tmp,text=True,errors='replace')
    assert any('invoke' in l and hook in l for l in code.splitlines()),hook
    if hook == 'radaraddon$tileCost':
        assert code.index('radaraddon$startTile') < code.index('RegionTexture.preUpload:') < code.index('RegionTexture.uploadBuffer:') < code.index('radaraddon$tileCost') < code.index('RegionTexture.postUpload:')
    if hook == 'radaraddon$awaitBounds':
        call = code[code.index('kotlin.Unit lambda$1$lambda$0('):]
        assert call.index('radaraddon$checkBounds') < call.index('radaraddon$awaitBounds') < call.index('Function3.invoke:')
        assert call.index('Function3.invoke:') < call.index('Function0.invoke:')
    if hook == 'radaraddon$readyPairs':
        call = code[code.index('kotlin.Unit placeAt$lambda$3('):]
        assert call.index('CollectionsKt.zip:') < call.index('radaraddon$readyPairs') < call.index('ServerShip.getShipAABB:')
    if hook == 'radaraddon$previewMaterialOnly':
        assert code.index('CopycatMaterialStore.setMaterial:') < code.index('radaraddon$previewMaterialOnly') < code.index('Method updateLight:')
    if hook == 'radaraddon$prepare':
        assert code.count('radaraddon$world:') >= 2
        target = 'LevelRenderer.m_253210_:' if release else 'LevelRenderer.prepareCullFrustum:'
        assert code.index('radaraddon$beforeCull:') < code.index(target) < code.index('radaraddon$afterCull:') < code.index('radaraddon$world:')
    print('PASS',hook)
