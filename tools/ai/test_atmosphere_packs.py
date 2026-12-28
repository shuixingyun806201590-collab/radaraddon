"""Read-only, offline check of the four supplied shader archives and existing client guards.

Run with a directory containing the ZIPs. No extraction, pack switching or GL context.
Exit nonzero on missing inputs, unexpected shader contracts or removed mod guards.
"""
import argparse
import hashlib
from pathlib import Path
import re
import sys
from zipfile import BadZipFile, ZipFile


CLIENT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/client"
PACKS = {
    "BSL_v8.4.02.2.zip": "program/final.glsl",
    "ComplementaryUnbound_r5.5.1.zip": "lib/pipelineSettings.glsl",
    "photon-main.zip": "include/buffers.glsl",
    "Helian-MMCO-v1.3.0-Sundial-Lite-edit.zip": "programs/composite/Composite13.frag",
}


def require(source, *patterns):
    for pattern in patterns:
        if not re.search(pattern, source, re.MULTILINE):
            raise ValueError(f"missing /{pattern}/")


def shader_contract(archive, filename, formats_file):
    # Photon has an outer Git archive directory. Follow the actual Overworld fragment
    # entry points, not a similarly named shader for the Nether or an unused library.
    roots = [n[:-len("shaders.properties")] for n in archive.namelist()
             if n.endswith("shaders/shaders.properties")]
    if len(roots) != 1:
        raise ValueError(f"expected one shader root, got {roots}")

    def read(file):
        return archive.read(roots[0] + file).decode("utf-8-sig").replace("\r", "")

    def fragment(entry):
        prefix = "" if helian else "world0/"
        body = read(prefix + "gbuffers_" + entry + ".fsh")
        program = re.search(r'^\s*#include\s+"/(programs?/[^"]+)"', body, re.MULTILINE)
        return read(program[1]) if program else body

    helian = filename.startswith("Helian")
    props = read("shaders.properties")
    clouds = fragment("clouds")
    weather = fragment("weather")
    formats = dict(re.findall(r"^\s*const int colortex(\d+)Format\s*=\s*(\w+);",
                              read(formats_file), re.MULTILINE))
    expected = {"0": "RGBA8" if helian else "R11F_G11F_B10F"}
    if helian:
        require(archive.read("Readme.md").decode(), r"Helian-MMCO \(Sundial lite edit\)")
        require(read("settings/CloudSettings.glsl"), r"^#define CLOUD_TYPE 2\b", r"^#define PLANE_CLOUD\s*$")
        require(read("lang/en_us.lang"), r"^value\.CLOUD_TYPE\.0=None")
        require(read("programs/composite/Composite4.frag"), r"#ifdef PLANE_CLOUD")
        require(props, r"^clouds\s*=\s*off", r"^blend\.gbuffers_weather\s*=\s*ZERO ONE ONE ZERO\s*$",
                r"^blend\.gbuffers_terrain\s*=\s*ONE ZERO ONE ZERO\s*$")
        require(weather, r"DRAWBUFFERS:4\b", r"gbufferData4\s*=\s*vec4\(.+rainOrSnow")
        expected.update({"4": "RGBA16F", "6": "R32UI"})
        result = "CLOUD_TYPE=0 PLANE_CLOUD=false | weather=4 ZERO ONE ONE ZERO"
    elif filename.startswith("photon"):
        require(props, r"^clouds\s*=\s*off", r"^blend\.gbuffers_weather\s*=\s*off\s*$",
                r"^blend\.gbuffers_weather\.colortex13\s*=\s*SRC_ALPHA ONE_MINUS_SRC_ALPHA ONE ONE_MINUS_SRC_ALPHA")
        require(weather, r"RENDERTARGETS:\s*13\b", r"get_rain_color\(\)", r"get_snow_color\(\)")
        settings = read("settings.glsl")
        layers = "CUMULUS CUMULUS_CONGESTUS ALTOCUMULUS CIRRUS NOCTILUCENT".split()
        for layer in layers:
            require(settings, rf"^\s*#define CLOUDS_{layer}\s*$")
            require(props, rf"\bCLOUDS_{layer}\b")
        require(settings, r"^\s*//#define BLOCKY_CLOUDS\s*$")
        expected["13"] = "RGBA16F"
        result = f"{archive.comment.decode('ascii')} | five layers + blocky off | weather=13 indexed blend"
    else:
        require(props, r"^\s*alphaTest\.gbuffers_weather\s*=\s*GREATER 0\.0001")
        require(weather, r"DRAWBUFFERS:0\b", r"gl_FragData\[0\]\s*=")
        if re.search(r"^\s*blend\.gbuffers_weather[.\s=]", props, re.MULTILINE):
            raise ValueError("unexpected weather blend override")
        if filename.startswith("BSL"):
            require(read("lang/en_US.lang"), r"BSL v8\.4\.02\.2", r"value\.CLOUDS\.0=.*Off")
            require(read("lib/settings.glsl"), r"^\s*#define CLOUDS 2\b")
            option, vanilla = "CLOUDS", 3
        else:
            require(archive.read("shaderFile_Versions.txt").decode(), re.escape(filename))
            require(read("lib/common.glsl"), r"^\s*#define SHADER_STYLE 4\b",
                    r"^\s*#define CLOUD_STYLE_DEFINE -1\b")
            require(read("lang/en_US.lang"), r"value\.CLOUD_STYLE_DEFINE\.0=.*OFF")
            expected["1"] = "R32F"
            option, vanilla = "CLOUD_STYLE_DEFINE", 50
        require(clouds, rf"#if {option} != {vanilla}\s+discard;")
        result = f"{option}=0 | weather=0 default blend"
    require(clouds, r"^\s*discard;")
    for index, fmt in expected.items():
        if formats.get(index) != fmt:
            raise ValueError(f"colortex{index} expected {fmt}, got {formats.get(index)}")
    return result + " | " + " ".join(f"colortex{i}={fmt}" for i, fmt in expected.items())


def client_guards():
    def java(name):
        source = (CLIENT / (name + ".java")).read_text(encoding="utf-8")
        return re.sub(r"//[^\n]*|/\*.*?\*/|\s+", "", source, flags=re.DOTALL)

    require(java("ShaderPipelineCompat"), r"skipNestedLevelRender\(\).*?\.screen!=null\)returntrue;",
            r"restoreAfterOffscreen\(.*?if\(skipNestedLevelRender\(\)\)return;.*?bindWrite\(",
            r"_glBindFramebuffer\(GL30\.GL_DRAW_FRAMEBUFFER,draw\)",
            r"_glBindFramebuffer\(GL30\.GL_READ_FRAMEBUFFER,read\)")
    require(java("GuiShaderSafeMesh"), r"getBuffer\(RenderType\.gui\(\)\)")
    require(java("SonicVapourRenderer"), r"if\(ShaderPipelineCompat\.shadowPass\(\)\)return;",
            r"booleanpack=ShaderPipelineCompat\.packInUse\(\);", r"try\(WorldRenderState.*?depthMask\(false\)",
            r"SonicVapourMaterial\.shader\(pack\)")
    require(java("SonicVapourMaterial"), r"pack\?GameRenderer\.getRendertypeEntitySolidShader\(\)")
    require(java("ConventionalShockwave"), r"booleanpack=ShaderPipelineCompat\.packInUse\(\);",
            r"booleanrefract=!pack&&[^;]+ConventionalShockwaveScene\.capture\(\)")


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("directory", type=Path, help="directory holding the four original ZIPs")
    directory = args.parse_args().directory
    failures = 0
    for filename, formats_file in PACKS.items():
        path = directory / filename
        try:
            with path.open("rb") as stream:
                digest = hashlib.sha256()
                for block in iter(lambda: stream.read(131072), b""):
                    digest.update(block)
                print(f"{filename} SHA256={digest.hexdigest()}")
                with ZipFile(stream) as archive:
                    print("  source OK:", shader_contract(archive, filename, formats_file))
        except (OSError, BadZipFile, KeyError, ValueError) as error:
            print(f"{filename}: {error}", file=sys.stderr)
            failures += 1
    try:
        client_guards()
        print("GUI, sonic vapour and shockwave source guards OK. No in-game or driver tests run.")
    except (OSError, ValueError) as error:
        print(f"Client guards: {error}", file=sys.stderr)
        failures += 1
    return int(failures != 0)


if __name__ == "__main__":
    sys.exit(main())
