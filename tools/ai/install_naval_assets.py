"""Promote reviewed art candidates into the existing fleet renderer; no geometry rescaling."""
from pathlib import Path
import re, shutil

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'docs/ai/assets'
JAVA = ROOT / 'src/main/java/com/yourname/radaraddon/fleet/client/model'
RES = ROOT / 'src/main/resources/assets/radaraddon'
SETS = {
    'essm': ('rim162_essm', 'ModelRim162Essm', 'rim162_essm'),
    'sm6': ('sm6_set/sm6_launch', 'ModelSm6Launch', 'sm6_launch'),
    'sm6_flight': ('sm6_set/sm6_flight', 'ModelSm6Flight', 'sm6_flight'),
    'sm6_booster': ('sm6_set/sm6_booster', 'ModelSm6Booster', 'sm6_booster'),
    'sm6_stowed': ('sm6_set/sm6_stowed', 'ModelSm6Stowed', 'sm6_stowed'),
    'sm6_tube': ('sm6_set/sm6_canister', 'ModelSm6Canister', 'sm6_canister'),
    'mk41_single': ('sm6_set/mk41_single', 'ModelMk41Single', 'mk41_single'),
    'mk41_eight': ('sm6_set/mk41_eight', 'ModelMk41Eight', 'mk41_eight'),
    'mk41_deck': ('sm6_set/mk41_deck', 'ModelMk41Deck', 'mk41_deck'),
    'contact_mine': ('naval_mines/ww2_contact_mine', 'ModelWw2ContactMine', 'ww2_contact_mine'),
    'mine_anchor': ('naval_mines/ww2_mine_anchor', 'ModelWw2MineAnchor', 'ww2_mine_anchor'),
    'mk62': ('naval_mines/mk62_quickstrike', 'ModelMk62Quickstrike', 'mk62_quickstrike'),
}

SETS_CLASSES = {v[1] + ".java" for v in SETS.values()}

def install():
    for visual, (folder, cls, stem) in SETS.items():
        source = ASSETS / folder
        code = (source / (cls + '.java')).read_text(encoding='utf-8')
        code = code.replace('package com.yourname.radaraddon.bread.client.model;',
            'package com.yourname.radaraddon.fleet.client.model;\nimport com.yourname.radaraddon.fleet.client.FleetGeometry;')
        code = code.replace('extends EntityModel<T> {', 'extends EntityModel<T> implements FleetGeometry {')
        code = code.replace('private final ModelPart root;', 'private final ModelPart root;\n    @Override public ModelPart fleetRoot() { return root; }')
        code = re.sub(r'"radaraddon",\s*"' + stem + '"', '"radaraddon", "fleet/' + visual + '"', code)
        # Art exporters can use a group named "case"; retain the group ID, escape only its Java variable.
        code = re.sub(r'\bPartDefinition case\b', 'PartDefinition casePart', code).replace('case.', 'casePart.')
        code = re.sub(r'--(?=\d)', '- -', code)
        (JAVA / (cls + '.java')).write_text(code, encoding='utf-8')
        shutil.copyfile(source / (stem + '.png'), RES / 'textures/fleet' / (visual + '.png'))
    print('Installed', len(SETS), 'models and opaque atlases; original coordinates retained.')

if __name__ == '__main__':
    install()
