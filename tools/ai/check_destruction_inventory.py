"""Source migration gate; --accept additionally requires recorded gameplay evidence.

This does not execute Forge, VS or CBC. Production-job numeric tests are separate.
"""
import argparse
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'src/main/java/com/yourname/radaraddon'
CARD = ROOT / 'docs/ai/weapon-destruction-inventory.json'


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--accept', action='store_true')
    args = parser.parse_args()
    data = json.loads(CARD.read_text(encoding='utf-8'))
    entries = [entry for group in data['groups'].values() for entry in group]
    assert len({e['source'] for e in entries}) == len(entries), 'duplicate entry'
    for entry in entries:
        assert (JAVA / entry['source']).is_file(), entry['source']
        assert entry['source_migrated'], entry['source']
    # All own weapon namespaces, not just files already listed in the inventory.
    pattern = re.compile(r'ExplosionInteraction\.(?:BLOCK|TNT)|new\s+ShellExplosion\s*\(')
    for folder in ['munitions', 'bread/procedures', 'ordnance', 'torpedo', 'minefield', 'magazine', 'rcws', 'fire']:
        for path in (JAVA / folder).rglob('*.java'):
            text = path.read_text(encoding='utf-8')
            text = re.sub(r'/\*.*?\*/|//[^\n]*', '', text, flags=re.S)
            assert not pattern.search(text), f'legacy structural explosion: {path}'
    blast = (JAVA / 'munitions/BlastDestroyPass.java').read_text(encoding='utf-8')
    assert 'MAX_BREAKS' not in blast and 'destroyBlock' not in blast
    nuke = (JAVA / 'munitions/big_cannon/NavalNukeShellProjectile.java').read_text(encoding='utf-8')
    assert 'punchLayer' not in nuke and 'super.calculateBlockPenetration' not in nuke
    assert 'onNuclearBomb(sl, blast.x, blast.y, blast.z, this)' in nuke
    guard = (JAVA / 'munitions/NukeDetonationGuard.java').read_text(encoding='utf-8')
    assert 'level.getChunk(' not in guard
    ai = (JAVA / 'munitions/TaovNukeStrike.java').read_text(encoding='utf-8')
    assert 'recentlySettled' not in ai and ':nuclear-ai' in ai
    bridge = (JAVA / 'mixin/cbc/MixinOwnCannonDestruction.java').read_text(encoding='utf-8')
    assert '"radaraddon".equals' in bridge and 'radaraddon$contactDenied' in bridge
    mixins = json.loads((ROOT / 'src/main/resources/mixins.radaraddon.json').read_text(encoding='utf-8'))
    for name in ['MixinDestructionBlockRevision', 'MixinDestructionParticles', 'cbc.MixinOwnCannonDestruction']:
        assert name in mixins['mixins'], name
    assert not re.search(r'new\s+Thread|CompletableFuture|\.parallelStream\(',
                         (JAVA / 'destruction/WeaponDestructionService.java').read_text(encoding='utf-8'))
    pending = [entry['source'] for entry in entries if entry['game_test'] != 'passed']
    print(f'PASS source migration gate: {len(entries)} entries; gameplay pending={len(pending)}')
    if args.accept and (pending or data.get('implementation_gaps')):
        raise SystemExit('NOT ACCEPTED: gameplay/performance evidence and implementation gaps remain in inventory')


if __name__ == '__main__':
    main()
