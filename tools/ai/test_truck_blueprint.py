"""Truck import regression: independently compare original cells/NBT and physical tyre geometry."""
import copy
import unittest
from truck_blueprint import SOURCE, OUTPUT, TAOV, ROOT
import json
from rotate_ai_blueprint import unpack
from vmod_contraptions import read_vschem
from jar_ai_blueprint import read_nbt


class TruckImportChecks(unittest.TestCase):
    model = 'truck'
    origin = (-6,-3,-3)
    facing = 'east'

    def setUp(self):
        self.source = SOURCE.with_name(self.model+'.vschem')
        self.output = OUTPUT.with_name(self.model+'.nbt')
        self.taov = TAOV.with_name('radaraddon-'+self.model+'.nbt')

    def test_taov_roundtrip(self):
        ground = read_nbt(self.output.read_bytes())[1]
        taov = read_nbt(self.taov.read_bytes())[1]
        self.assertEqual(taov['schematicsKey'][1], {'namespace': (8, 'radaraddon'), 'name': (8, self.model)})
        c = taov['schematicsContent'][1]
        data, pal, tags = (c[k][1] for k in ('block_data', 'offset_palette', 'saved_be_tags'))
        blocks = ground['blocks'][1][1]
        gp = ground['palette'][1][1]
        anchor = next(b['pos'][1][1] for b in blocks if gp[b['state'][1]]['Name'][1] == 'taov_core:ai_schematic')
        # TAOV deserializePalette calls VMod toId for each decoded state.
        # Repeated states reuse the first ID and do not consume another slot.
        loaded = []
        for i in range(pal['size'][1]):
            state = pal[str(i)][1]
            if state not in loaded:
                loaded.append(state)
        self.assertEqual(len(loaded), pal['size'][1], 'TAOV would compact this palette')
        self.assertEqual(data['size'][1], len(blocks))
        for i,b in enumerate(blocks):
            v = data[str(i)][1]
            self.assertEqual(unpack(v['pos'][1]), tuple(b['pos'][1][1][j]-anchor[j] for j in range(3)))
            self.assertEqual(loaded[v['paletteId'][1]], gp[b['state'][1]])
            if 'nbt' in b:
                tag = dict(tags['element_'+str(v['extraDataId'][1])][1])
                for k in ('x','y','z'): tag.pop(k)
                self.assertEqual(tag,b['nbt'][1])
        index = (ROOT/'src/main/resources/data/radaraddon/ai_schematics/index.txt').read_text(encoding='utf-8').splitlines()
        self.assertEqual(index.count(self.taov.name),1)
        units = json.loads((ROOT/'src/main/resources/data/radaraddon/ai_vehicles'/(self.model+'_test.json')).read_text())
        self.assertEqual(units[0]['namespace']+':'+units[0]['name'], 'radaraddon:'+self.model)

    def test_import_and_front_axle(self):
        original = read_vschem(self.source.read_bytes())
        root = read_nbt(self.output.read_bytes())[1]
        entries = next(iter(original['gridData'][1].values()))[1][1]
        pal = original['blockPalette'][1][1]
        outpal = root['palette'][1][1]
        out = {tuple(b['pos'][1][1]): b for b in root['blocks'][1][1]}
        self.assertEqual(len(out), len(entries) + 3)
        self.assertEqual(root['gv'][1]['kind'][1], 'unarmed')
        wheels = []
        for cell in entries:
            xyz = tuple(cell[k][1] for k in ('x', 'y', 'z'))
            target = out[tuple(a-b for a,b in zip(xyz,self.origin))]
            state = pal[cell['pid'][1]]
            new = outpal[target['state'][1]]
            self.assertEqual(state['Name'], new['Name'])
            if state['Name'][1] == 'radaraddon:car_tire_medium':
                props, nextprops = state['Properties'][1], new['Properties'][1]
                self.assertEqual(nextprops['facing'][1], self.facing)
                # West's right is north; east's right is south. Reversing side preserves wheel centres.
                def centre(prop):
                    south = (prop['side'][1]=='right') == (prop['facing'][1]=='east')
                    return xyz[2] + .5 + (1 if south else -1)*1.125
                before, after = centre(props), centre(nextprops)
                self.assertEqual(before, after)
                wheels.append(xyz)
            else:
                self.assertEqual(state, new)
            if cell['edi'][1] >= 0:
                tag = copy.deepcopy(original['extraBlockData'][1][1][cell['edi'][1]])
                for field in ('x', 'y', 'z', 'KineticPos', 'Source', 'Network'):
                    tag.pop(field, None)
                self.assertEqual(target['nbt'][1], tag)
        self.assertEqual(len(wheels), 6 if self.model=='truck' else 8)
        direction = 1 if self.facing=='east' else -1
        xs = [p[0]*direction for p in wheels]
        steering = [x for x in xs if x-min(xs)>=.6*(max(xs)-min(xs))]
        fixed = [x for x in xs if x not in steering]
        self.assertEqual(sorted(steering), [3,3] if self.model=='truck' else [3,3,5,5])
        self.assertEqual(sum(steering)/len(steering)-sum(fixed)/len(fixed),6)
        core = out[tuple(root['gv'][1]['core'][1][1])]
        self.assertEqual(outpal[core['state'][1]]['Properties'][1]['facing'][1], self.facing)
        self.assertEqual(core['nbt'][1]['DriveModel'][1], self.model)


class EightWheelImportChecks(TruckImportChecks):
    model = 'ifv8'
    origin = (-8,-2,-2)
    facing = 'west'


if __name__ == '__main__':
    unittest.main()
