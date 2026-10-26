"""Offline VS 2.3 beta.10 collision-budget workaround; only changes lodDetail.

Exit Minecraft/server before apply/restore. This is a bounded workaround, not a
native-engine fix. Keep the generated backup; restore refuses concurrent edits.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import tempfile
import tomllib
import uuid
import zipfile

VERSION = '2.3.0-beta.10'
DETAIL = 65536
RELATIVE = Path('config/valkyrienskies/vs_core_server.json')


def sha(data):
    return hashlib.sha256(data).hexdigest()


def unique_pairs(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError('Duplicate JSON key: ' + key)
        result[key] = value
    return result


def reject_constant(value):
    raise ValueError('Non-finite JSON number: ' + value)


def decode(data):
    return json.loads(data.decode('utf-8-sig'), object_pairs_hook=unique_pairs,
                      parse_constant=reject_constant)


def atomic_checked(path, expected, data):
    # Stage on the same volume. Refuse changed contents before the atomic replace.
    name = None
    try:
        with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as out:
            name = out.name
            out.write(data)
            out.flush()
            os.fsync(out.fileno())
        if path.read_bytes() != expected:
            raise ValueError('Config changed while staging; nothing replaced')
        os.replace(name, path)
        name = None
    finally:
        if name is not None:
            Path(name).unlink(missing_ok=True)


def apply(game):
    game = game.resolve(strict=True)
    candidates = list((game / 'mods').glob('valkyrienskies*.jar'))
    if len(candidates) != 1:
        raise ValueError('Expected exactly one valkyrienskies jar')
    with zipfile.ZipFile(candidates[0]) as jar:
        mods = tomllib.loads(jar.read('META-INF/mods.toml').decode('utf-8'))['mods']
    versions = [m['version'] for m in mods if m['modId'] == 'valkyrienskies']
    if versions != [VERSION]:
        raise ValueError('Only tested with VS ' + VERSION + '; refusing another version')
    path = game / RELATIVE
    before = path.read_bytes()
    cfg = decode(before)
    lod = cfg['physics']['lodDetail']
    if type(lod) is not int or lod < 0:
        raise ValueError('Expected a non-negative integer lodDetail')
    if lod >= DETAIL:
        return {'changed': False, 'lodDetail': lod}
    cfg['physics']['lodDetail'] = DETAIL
    after = (json.dumps(cfg, ensure_ascii=False, indent=2, allow_nan=False) + '\n').encode('utf-8')
    backup = game / 'radaraddon-backups' / ('vs-collision-' + uuid.uuid4().hex)
    backup.mkdir(parents=True, exist_ok=False)
    (backup / 'vs_core_server.before.json').write_bytes(before)
    manifest = {'game': str(game), 'beforeSha256': sha(before), 'afterSha256': sha(after),
                'oldDetail': lod, 'newDetail': DETAIL, 'vsVersion': VERSION}
    (backup / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding='utf-8')
    atomic_checked(path, before, after)
    return {'changed': True, 'oldDetail': lod, 'lodDetail': DETAIL, 'backup': str(backup)}


def restore(game, backup):
    game = game.resolve(strict=True)
    backup = backup.resolve(strict=True)
    if not backup.is_relative_to(game / 'radaraddon-backups'):
        raise ValueError('Backup must belong to this game directory')
    manifest = decode((backup / 'manifest.json').read_bytes())
    if Path(manifest['game']).resolve() != game:
        raise ValueError('Backup belongs to another game directory')
    before = (backup / 'vs_core_server.before.json').read_bytes()
    if sha(before) != manifest['beforeSha256']:
        raise ValueError('Backup checksum mismatch')
    path = game / RELATIVE
    current = path.read_bytes()
    if sha(current) != manifest['afterSha256']:
        raise ValueError('Config changed since patch; refusing to overwrite later edits')
    atomic_checked(path, current, before)
    return {'restored': True, 'lodDetail': manifest['oldDetail']}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['apply', 'restore'])
    parser.add_argument('--game-dir', type=Path, required=True)
    parser.add_argument('--backup', type=Path)
    args = parser.parse_args()
    if args.action == 'restore' and not args.backup:
        parser.error('restore requires --backup')
    result = apply(args.game_dir) if args.action == 'apply' else restore(args.game_dir, args.backup)
    print(json.dumps(result, ensure_ascii=False))
