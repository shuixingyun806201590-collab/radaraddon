"""Compile production sky strips against a small GL adapter. Run with the project LWJGL classpath."""
from pathlib import Path

root=Path(__file__).resolve().parents[3]
source=root/'src/main/java/com/yourname/radaraddon/dhground/client'
out=root/'build/sky-strips'
out.mkdir(parents=True,exist_ok=True)
gpu=(source/'DhGroundSkyGpu.java').read_text()
cpu=(source/'DhGroundMeshSky.java').read_text()
cpu=cpu[cpu.index('final class DhGroundMeshSky'):cpu.index('// Shared uniforms')]+cpu[cpu.index('static void hazeBand'):]
gpu=gpu[gpu.index('final class DhGroundSkyGpu'):]
text=(Path(__file__).with_name('SkyStrips.java.in')).read_text()
for part in [cpu,gpu]:
    part=part.replace('net.minecraft.client.renderer.GameRenderer::','GameRenderer::')
    part=part.replace('com.yourname.radaraddon.client.ShaderPipelineCompat.','Compat.')
    text+='\n'+part
(out/'SkyStrips.java').write_text(text)
