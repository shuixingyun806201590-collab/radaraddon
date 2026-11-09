"""Verify the sonic-vapour mesh with Minecraft's BufferBuilder and the supplied Oculus/BSL programs."""
import argparse
import os
import re
import subprocess
import tempfile
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
CLIENT = ROOT / 'src/main/java/com/yourname/radaraddon/client'

def verify_mesh_sources():
    for filename, count in [('NavalLandingPodCabinMesh.java', 4), ('NukeSpectacleRenderer.java', 5)]:
        text = (CLIENT / filename).read_text(encoding='utf-8')
        if filename == 'NavalLandingPodCabinMesh.java':
            assert 'DefaultVertexFormat.POSITION_TEX_COLOR' in text and 'GameRenderer::getPositionTexColorShader' in text
        else:
            assert text.count('FAR_MESH.beginWorldTexture(VertexFormat.Mode.QUADS)') == 2
            guard = (CLIENT / 'ImmediateMeshGuard.java').read_text(encoding='utf-8')
            assert 'return begin(mode, DefaultVertexFormat.POSITION_TEX_COLOR, true);' in guard
        assert len(re.findall(r'\.uv\([^;\n]+?\)\.color\([^;\n]+?\)\.endVertex\(\)', text)) >= count, filename
        assert not re.search(r'\.color\([^;\n]*\)\.uv\(', text), filename
    print('PASS textured cabin, nuclear billboard and card UV/color order')

def check_runtime(oculus, bsl):
    def bytecode(name, verbose=False):
        return subprocess.check_output(['javap', '-p', '-v' if verbose else '-c', '-cp', str(oculus), name],
                                       encoding='utf-8', errors='replace')
    mixin = bytecode('net.irisshaders.iris.mixin.MixinGameRenderer', True)
    assert re.search(r'method=\["getPositionTexColorShader","getPositionColorTexShader"\]', mixin)
    pos_method = mixin[mixin.index('private static void iris$overridePositionTexColorShader'):].split('private static void',2)[1]
    assert 'ShaderKey.TEXTURED_COLOR' in pos_method
    key_text = bytecode('net.irisshaders.iris.pipeline.programs.ShaderKey')
    def key(name):
        return re.search(r'// String '+name+r'\s*\n(.*?)putstatic', key_text, re.S).group(1)
    assert 'f_85819_' in key('TEXTURED_COLOR') and 'ONE_TENTH_ALPHA' in key('TEXTURED_COLOR')
    assert 'IrisVertexFormats.ENTITY' in key('ENTITIES_SOLID_DIFFUSE') and 'AlphaTests.OFF' in key('ENTITIES_SOLID_DIFFUSE')
    entity_methods = re.findall(r'private static void iris\$.*?(?=private static void|\Z)', mixin, re.S)
    assert any('method=["getRendertypeEntitySolidShader"]' in m and 'ShaderKey.ENTITIES_SOLID_DIFFUSE' in m for m in entity_methods)
    with ZipFile(bsl) as pack:
        entity = pack.read('shaders/program/gbuffers_entities.glsl').decode()
        settings = pack.read('shaders/shaders.properties').decode()
        assert 'texture2D(texture, texCoord) * color' in entity and 'gl_FragData[0] = albedo;' in entity
        assert 'if(lightningBolt > 0.5)' in entity and entity.count('albedo.a = 1.0;') == 1
        assert not re.search(r'^\s*(alphaTest|blend)\.gbuffers_entities\s*=', settings, re.M)
    print('PASS installed Oculus vertex locations, alpha test, and BSL texture/color/alpha and blend contracts')

def classpath(args):
    cache = Path(os.environ.get('GRADLE_USER_HOME',Path.home()/'.gradle'))/'caches'
    m2 = cache/'modules-2/files-2.1'
    if args.classpath:
        return args.classpath
    jars = []
    if args.minecraft:
        jars.append(args.minecraft)
    else:
        named = sorted((cache/'forge_gradle/minecraft_user_repo').rglob('forge-1.20.1-*_mapped_official_1.20.1.jar'))
        if not named:
            raise SystemExit('Supply a named Forge/Minecraft 1.20.1 jar with --minecraft')
        jars.append(named[0])
    for group,artifact in [('com.google.guava','guava'),('com.google.guava','failureaccess'),('it.unimi.dsi','fastutil'),
                           ('com.mojang','logging'),('org.slf4j','slf4j-api'),('org.joml','joml'),('org.lwjgl','lwjgl'),
                           ('org.apache.commons','commons-lang3'),('com.mojang','datafixerupper'),('com.google.code.gson','gson'),
                           ('com.mojang','brigadier'),('net.minecraftforge','mergetool')]:
        matches=sorted((m2/group/artifact).glob('**/*.jar'))
        jars.extend(p for p in matches if not p.name.endswith(('-sources.jar','-javadoc.jar')) and
                    ('-natives-' not in p.name or p.name.endswith(('-natives-windows.jar','-natives-linux.jar','-natives-macos.jar','-natives-macos-arm64.jar'))))
    return os.pathsep.join(str(p) for p in jars)

def main():
    p=argparse.ArgumentParser()
    p.add_argument('--oculus',type=Path,required=True)
    p.add_argument('--bsl',type=Path,required=True)
    p.add_argument('--minecraft',type=Path)
    p.add_argument('--classpath',help='override classpath, including 1.20.1 mapped game and LWJGL runtime/native jars')
    args=p.parse_args()
    verify_mesh_sources()
    check_runtime(args.oculus,args.bsl)
    cp=classpath(args)
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,str(CLIENT/'SonicVapourMaterial.java'),
                        str(ROOT/'tools/ai/fixtures/bsl/VapourVertexHarness.java')],check=True)
        subprocess.run(['java','-cp',tmp+os.pathsep+cp,'com.yourname.radaraddon.client.VapourVertexHarness'],check=True)

if __name__=='__main__':
    main()
