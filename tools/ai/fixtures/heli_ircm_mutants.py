"""Isolated, valid-format counterexamples for the HELI-IRCM resource checks.

This module only constructs Files snapshots. It never edits the working tree,
calls the importer, or decides whether a counterexample was detected.
"""
import copy
import json
import re
import struct
import zlib


def _json(files, path, document):
    return files.changed(path, json.dumps(document, ensure_ascii=False))


def _nodes(document):
    def walk(node):
        yield node
        for child in node['children']:
            yield from walk(child)
    for node in document['nodes']:
        yield from walk(node)


def _node(document, name):
    return next(node for node in _nodes(document) if node['name'] == name)


def _replace(text, old, new):
    if old not in text:
        raise AssertionError('mutant anchor missing: ' + old)
    return text.replace(old, new, 1)


def _annotated_png(blob):
    """Add a legal ancillary chunk; dimensions, image pixels and CRCs stay valid."""
    if blob[:8] != b'\x89PNG\r\n\x1a\n':
        raise AssertionError('mutant requires a PNG')
    offset = 8
    while offset < len(blob):
        size = struct.unpack_from('>I', blob, offset)[0]
        if blob[offset + 4:offset + 8] == b'IEND':
            kind, data = b'tEXt', b'Comment\x00HELI-IRCM mutation fixture'
            chunk = struct.pack('>I', len(data)) + kind + data
            chunk += struct.pack('>I', zlib.crc32(kind + data) & 0xffffffff)
            return blob[:offset] + chunk + blob[offset:]
        offset += size + 12
    raise AssertionError('mutant PNG has no IEND')


def _glb(blob):
    magic, version, size = struct.unpack_from('<III', blob)
    if magic != 0x46546c67 or version != 2 or size != len(blob):
        raise AssertionError('mutant requires GLB 2')
    chunks, offset = [], 12
    while offset < len(blob):
        length, kind = struct.unpack_from('<II', blob, offset)
        chunks.append((kind, blob[offset + 8:offset + 8 + length]))
        offset += 8 + length
    document = json.loads(next(data for kind, data in chunks if kind == 0x4e4f534a))
    return document, chunks


def _pack_glb(document, chunks):
    encoded = json.dumps(document, ensure_ascii=False, separators=(',', ':')).encode()
    encoded += b' ' * (-len(encoded) % 4)
    payload = b''
    for kind, data in chunks:
        if kind == 0x4e4f534a:
            data = encoded
        if len(data) % 4:
            data += b'\x00' * (-len(data) % 4)
        payload += struct.pack('<II', len(data), kind) + data
    return struct.pack('<III', 0x46546c67, 2, 12 + len(payload)) + payload


def _embedded_png(blob, replacement):
    """Keep the GLB image chain internally valid when source + runtime change."""
    document, chunks = _glb(blob)
    image_view = document['images'][0]['bufferView']
    view = document['bufferViews'][image_view]
    start, old_size = view.get('byteOffset', 0), view['byteLength']
    old_span, new_span = (old_size + 3) // 4 * 4, (len(replacement) + 3) // 4 * 4
    delta = new_span - old_span
    binary = next(data for kind, data in chunks if kind == 0x004e4942)
    following = [v.get('byteOffset', 0) for i, v in enumerate(document['bufferViews'])
                 if i != image_view and v.get('byteOffset', 0) > start]
    if following and min(following) < start + old_span:
        raise AssertionError('mutant image overlaps another bufferView')
    binary = binary[:start] + replacement + b'\x00' * (new_span - len(replacement)) + binary[start + old_span:]
    view['byteLength'] = len(replacement)
    for i, other in enumerate(document['bufferViews']):
        if i != image_view and other.get('byteOffset', 0) > start:
            other['byteOffset'] = other.get('byteOffset', 0) + delta
    document['buffers'][0]['byteLength'] += delta
    chunks = [(kind, binary if kind == 0x004e4942 else data) for kind, data in chunks]
    return _pack_glb(document, chunks)


def build(t, real):
    """Return (description, isolated Files snapshot, checker category) tuples."""
    mutants = []

    def add(description, files, category):
        mutants.append((description, files, category))

    pod, left, right = 'heli_ircm_pod', 'heli_ircm_wingtip_left', 'heli_ircm_wingtip_right'
    sam = lambda model: t.A + 'sam_models/' + model + '.json'
    png = lambda model: t.A + 'textures/sam/' + model + '.png'
    block = lambda model: t.A + 'models/block/' + model

    add('missing runtime PNG', real.changed(png(left), None), 'art')
    add('runtime PNG bytes changed with valid PNG encoding',
        real.changed(png(pod), _annotated_png(real.raw(png(pod)))), 'art')
    linked_png = _annotated_png(real.raw(t.ART + 'heli_ircm.png'))
    linked = real.changed(t.ART + 'heli_ircm.png', linked_png)
    linked = linked.changed(t.ART + 'heli_ircm.glb', _embedded_png(real.raw(t.ART + 'heli_ircm.glb'), linked_png))
    for model in (pod, pod + '_body', pod + '_head_yaw', pod + '_head_pitch'):
        linked = linked.changed(png(model), linked_png)
    add('source, GLB embedded image and all matching runtime PNGs changed together', linked, 'art')
    document, chunks = _glb(real.raw(t.ART + 'heli_ircm.glb'))
    document['nodes'][0]['translation'][0] += .025
    add('source GLB geometry changed while remaining a valid GLB',
        real.changed(t.ART + 'heli_ircm.glb', _pack_glb(document, chunks)), 'art')

    document = real.json(sam(pod))
    _node(document, 'head_yaw')['children'] = []
    add('missing head_pitch node and mesh', _json(real, sam(pod), document), 'geometry')
    document = real.json(sam(pod))
    _node(document, 'head_pitch')['p'] = [0, -.255, 0]
    add('head_pitch uses local GLB translation as absolute Sam pivot', _json(real, sam(pod), document), 'geometry')
    document = real.json(sam(pod))
    yaw, root = _node(document, 'head_yaw'), _node(document, 'pod_fixed')
    pitch = next(child for child in yaw['children'] if child['name'] == 'head_pitch')
    yaw['children'].remove(pitch)
    root['children'].append(pitch)
    add('head_pitch detached from yaw while static geometry stays unchanged', _json(real, sam(pod), document), 'geometry')

    document = real.json(sam(pod))
    for node in _nodes(document):
        for q in node['q']:
            for offset in range(4, 32, 8):
                q[offset] = 1 - q[offset]
    add('Sam V coordinates flipped', _json(real, sam(pod), document), 'geometry')
    document = real.json(sam(pod))
    q = _node(document, 'head_pitch')['q']
    if q[0] == q[1]:
        raise AssertionError('duplicate-face mutant needs distinct faces')
    q[0] = copy.deepcopy(q[1])
    add('one face replaced by another without changing face count', _json(real, sam(pod), document), 'geometry')
    document = real.json(sam(left))
    next(node for node in _nodes(document) if node['q'])['q'].pop()
    add('one Sam face removed', _json(real, sam(left), document), 'geometry')
    document = real.json(sam(pod))
    node = _node(document, 'head_pitch')
    q = node['q'][0]
    node['q'][0] = q[:8] + q[24:32] + q[16:24] + q[8:16]
    add('triangle winding reversed with its UV and normal values retained', _json(real, sam(pod), document), 'geometry')
    document = real.json(sam(left))
    q = next(node for node in _nodes(document) if node['q'])['q'][0]
    for offset in range(0, 32, 8):
        q[offset + 5:offset + 8] = [-value for value in q[offset + 5:offset + 8]]
    add('normal direction reversed without changing positions', _json(real, sam(left), document), 'geometry')
    swapped = real.changed(sam(left), real.raw(sam(right))).changed(sam(right), real.raw(sam(left)))
    add('left and right Sam resources swapped', swapped, 'geometry')
    document = real.json(sam(left))
    for node in _nodes(document):
        node['p'][0], node['p'][2] = -node['p'][0], -node['p'][2]
        for q in node['q']:
            for offset in range(0, 32, 8):
                for axis in (0, 2, 5, 7):
                    q[offset + axis] = -q[offset + axis]
    add('right pod made by turning left pod 180 degrees instead of mirroring', _json(real, sam(right), document), 'geometry')
    split_path = sam(pod + '_head_pitch')
    document = real.json(split_path)
    for node in _nodes(document):
        for axis, shift in enumerate((0, -.065, -.52)):
            node['p'][axis] += shift
            for q in node['q']:
                for offset in range(axis, 32, 8):
                    q[offset] += shift
    add('split head geometry retains its world origin instead of rebasing', _json(real, split_path, document), 'geometry')

    path = block(left) + '.obj'
    text, count = re.subn(r'^f [^\n]*(?:\n|$)', '', real.text(path), count=1, flags=re.M)
    if count != 1:
        raise AssertionError('OBJ face mutant anchor missing')
    add('production OBJ loses a face', real.changed(path, text), 'resources')
    path = block(right) + '.mtl'
    add('MTL points right model at left texture', real.changed(path, _replace(real.text(path),
        'map_Kd radaraddon:sam/' + right, 'map_Kd radaraddon:sam/' + left)), 'resources')
    path = t.A + 'blockstates/' + left + '.json'
    document = real.json(path)
    document['variants']['facing=east']['y'] = 270
    add('east blockstate rotates the wrong way', _json(real, path, document), 'resources')
    path = t.A + 'models/item/' + right + '.json'
    document = real.json(path)
    document['parent'] = 'radaraddon:block/' + left
    add('right item inherits the left block model', _json(real, path, document), 'resources')
    path = t.D + 'radaraddon/loot_tables/blocks/' + right + '.json'
    document = real.json(path)
    document['pools'][0]['entries'][0]['name'] = 'radaraddon:' + left
    add('right block drops the left item', _json(real, path, document), 'resources')
    path = t.A + 'lang/zh_cn.json'
    document = real.json(path)
    del document['block.radaraddon.' + pod]
    add('new Chinese block name missing', _json(real, path, document), 'resources')
    document = real.json(t.ATLAS)
    document['sources'] = [entry for entry in document['sources']
                           if entry.get('resource') != 'radaraddon:sam/' + right]
    add('right texture omitted from the block atlas', _json(real, t.ATLAS, document), 'resources')
    recipe = {'type': 'minecraft:crafting_shapeless', 'ingredients': [{'item': 'minecraft:stone'}],
              'result': {'item': 'radaraddon:' + pod}}
    add('unexpected appearance-item recipe added',
        _json(real, t.D + 'radaraddon/recipes/heli_ircm_mutant.json', recipe), 'resources')

    collision_path = t.J + 'heliircm/HeliIrcmCollision.java'
    collision_source = '''package com.yourname.radaraddon.heliircm;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
public final class HeliIrcmCollision {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
    public static final RegistryObject<Block> POD = BLOCKS.register("heli_ircm_pod", () -> new Block(BlockBehaviour.Properties.of()));
    public static void register(IEventBus bus) { BLOCKS.register(bus); }
}
'''
    mod_path = t.J + 'RadarAddonMod.java'
    original_call = 'com.yourname.radaraddon.heliircm.HeliIrcmRegistry.register(bus);'
    collision = real.changed(collision_path, collision_source)
    collision = collision.changed(mod_path, _replace(real.text(mod_path), original_call,
        original_call + '\n      com.yourname.radaraddon.heliircm.HeliIrcmCollision.register(bus);'))
    add('another connected registry registers the same block ID', collision, 'registration')
    path = t.J + 'heliircm/HeliIrcmRegistry.java'
    add('two item entries reuse the left ID', real.changed(path, _replace(real.text(path),
        'ITEMS.register("' + right + '"', 'ITEMS.register("' + left + '"')), 'registration')
    mod = _replace(real.text(mod_path), '      ' + original_call + '\n', '')
    mod = _replace(mod, '      BLOCKS.register(bus);', '      ' + original_call + '\n      BLOCKS.register(bus);')
    add('dependent appearance registry registered before main block registry', real.changed(mod_path, mod), 'registration')

    path = t.A + 'lang/en_us.json'
    document = real.json(path)
    old_key = next(key for key in document if 'heli_ircm' not in key)
    del document[old_key]
    add('existing unrelated translation removed', _json(real, path, document), 'preservation')
    path = t.J + 'fleet/client/SamModels.java'
    add('existing SamModels texture routing changed outside the whitelist', real.changed(path,
        _replace(real.text(path), '"textures/sam/"', '"textures/heli_ircm/"')), 'preservation')
    path = 'AGENTS_HANDOFF.md'
    handoff = real.text(path)
    other_line = next(line for line in handoff.splitlines(keepends=True)
                      if line.startswith('- ') and 'HELI-IRCM' not in line and 'heli-ircm-int' not in line)
    add('another task removed from the existing handoff', real.changed(path, _replace(handoff, other_line, '')), 'preservation')
    return mutants
