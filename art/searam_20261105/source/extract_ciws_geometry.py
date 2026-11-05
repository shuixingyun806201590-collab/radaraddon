"""Lossless numeric transcription of the pinned Java ModelPart geometry; no source assets are changed."""
import hashlib
import json
import math
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent
SOURCE = 'src/main/java/com/yourname/radaraddon/client/model/CiwsTurretModel.java'
TEXTURE = 'src/main/resources/assets/radaraddon/textures/entities/jin_fang_pao_shi_ti_.png'
GLOW = 'src/main/resources/assets/radaraddon/textures/entities/jin_fang_pao_shi_ti_fa_guang_.png'
REF = 'c627a413d9cfd6f131aa152122e7c6ce6e1e7385'


def git_blob_sha(data):
    return hashlib.sha1(b'blob ' + str(len(data)).encode() + b'\0' + data).hexdigest()


def numbers(text):
    return [float(v.strip().removesuffix('F')) for v in text.split(',')]


data = (ROOT / SOURCE).read_bytes()
text = data.decode('utf-8')
body = text.split('public static LayerDefinition createBodyLayer() {', 1)[1].split('return LayerDefinition.create(', 1)[0]
parts = []
variables = {'partdefinition': None}
pattern = re.compile(r'(?:PartDefinition\s+(\w+)\s*=\s*)?(\w+)\.addOrReplaceChild\("([^"\n]+)",\s*(.*?)\s*,\s*PartPose\.(offsetAndRotation|offset)\(([^)]*)\)\);', re.S)
cube_pattern = re.compile(r'\.texOffs\((\d+),\s*(\d+)\)\.addBox\((.*?)new CubeDeformation\(([-\d.]+)F\)\)', re.S)
for match in pattern.finditer(body):
    variable, owner, name, builder, pose, args = match.groups()
    assert owner in variables, (name, owner)
    values = numbers(args)
    cubes = []
    for index, cube_match in enumerate(cube_pattern.finditer(builder)):
        u, v, coords, deform = cube_match.groups()
        xyzwhd = numbers(coords.strip().removesuffix(','))
        assert len(xyzwhd) == 6, (name, xyzwhd)
        cubes.append({'name': f'{name}_{index}', 'origin': xyzwhd[:3], 'size': xyzwhd[3:],
                      'uv_offset': [int(u), int(v)], 'mirror': False, 'deform': float(deform)})
    assert len(cubes) == builder.count('.addBox('), name
    assert '.mirror(' not in builder, 'Review mirror state before extending this converter'
    part = {'name': name, 'parent': variables[owner], 'pivot': values[:3],
            'rotation_radians': values[3:] if pose == 'offsetAndRotation' else [0.0, 0.0, 0.0],
            'cubes': cubes}
    part['rotation_degrees'] = [math.degrees(v) for v in part['rotation_radians']]
    parts.append(part)
    if variable:
        variables[variable] = name

assert len(parts) == body.count('.addOrReplaceChild(')
assert sum(len(p['cubes']) for p in parts) == body.count('.addBox(')
result = {
    'source_commit': REF,
    'source_path': SOURCE,
    'source_git_blob_sha': git_blob_sha(data),
    'format': 'Minecraft Java ModelPart/CubeListBuilder; local cuboids with box UVs',
    'units_per_block': 16,
    'texture_size': [256, 256],
    'texture': {'path': TEXTURE, 'git_blob_sha': git_blob_sha((ROOT / TEXTURE).read_bytes())},
    'emissive_texture': {'path': GLOW, 'git_blob_sha': git_blob_sha((ROOT / GLOW).read_bytes())},
    'coordinate_notes': [
        'Numbers copied from Java without size, UV, pivot or Euler edits.',
        'pivot is each ModelPart local translation from its parent, not a global Blockbench pivot.',
        'ModelPart applies translate then Z/Y/X rotations (matrix Rz * Ry * Rx). Euler source values are radians; degrees are derived only.',
        'Java model Y grows downward; the default barrel points along negative Z.',
        'CubeDeformation inflates minimum by -deform and maximum by +deform; UVs still use the uninﬂated size.',
        'Root all has translation (0,24,0). To display grounded in blocks, transform assembled Java coordinates to (-x/16,(24-y)/16,z/16).',
        'The game BER additionally offsets world X/Z by .5 and world Y by .001; these renderer offsets are not geometry.',
        'Default resting facing 180 degrees makes base/yaw yRot zero. yaw/base runtime animation replaces those yRot components.',
    ],
    'animation': {
        'base_yRot_radians': 'facingYawRad - pi',
        'yaw_yRot_radians': 'yawRad - pi',
        'pitch_xRot_radians': 'pitchRad',
        'gun_zRot_radians': 'firing ? fireAgeTicks * pi / 180 * -36 : 0',
        'type': 'Procedural setupAnim in Java; no separate JSON animation asset for this runtime model',
    },
    'parts': parts,
}
(ROOT / 'ciws_source_geometry.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
print(json.dumps({'parts': len(parts), 'cuboids': sum(len(p['cubes']) for p in parts), 'source_git_blob_sha': result['source_git_blob_sha']}, indent=2))
