"""Truck import regression: independently compare original cells/NBT and physical tyre geometry."""
import copy
import unittest
from truck_blueprint import SOURCE, OUTPUT
from vmod_contraptions import read_vschem
from jar_ai_blueprint import read_nbt


class TruckImportChecks(unittest.TestCase):
    def test_import_and_front_axle(self):
        original = read_vschem(SOURCE.read_bytes())
        root = read_nbt(OUTPUT.read_bytes())[1]
        entries = next(iter(original['gridData'][1].values()))[1][1]
        pal = original['blockPalette'][1][1]
        outpal = root['palette'][1][1]
        out = {tuple(b['pos'][1][1]): b for b in root['blocks'][1][1]}
        self.assertEqual(len(out), len(entries) + 1)
        self.assertEqual(root['gv'][1]['kind'][1], 'unarmed')
        wheels = []
        for cell in entries:
            xyz = tuple(cell[k][1] for k in ('x', 'y', 'z'))
            target = out[(xyz[0]+6, xyz[1]+3, xyz[2]+3)]
            state = pal[cell['pid'][1]]
            new = outpal[target['state'][1]]
            self.assertEqual(state['Name'], new['Name'])
            if state['Name'][1] == 'radaraddon:car_tire_medium':
                props, nextprops = state['Properties'][1], new['Properties'][1]
                self.assertEqual(nextprops['facing'][1], 'east')
                # West's right is north; east's right is south. Reversing side preserves wheel centres.
                before = xyz[2] + .5 + (-1 if props['side'][1] == 'right' else 1) * 1.125
                after = xyz[2] + .5 + (1 if nextprops['side'][1] == 'right' else -1) * 1.125
                self.assertEqual(before, after)
                wheels.append(xyz)
            else:
                self.assertEqual(state, new)
            if cell['edi'][1] >= 0:
                tag = copy.deepcopy(original['extraBlockData'][1][1][cell['edi'][1]])
                for field in ('x', 'y', 'z', 'KineticPos', 'Source', 'Network'):
                    tag.pop(field, None)
                self.assertEqual(target['nbt'][1], tag)
        self.assertEqual(len(wheels), 6)
        rear, front = min(p[0] for p in wheels), max(p[0] for p in wheels)
        steering = [p for p in wheels if p[0]-rear >= .6*(front-rear)]
        self.assertEqual(steering, [p for p in wheels if p[0] == 3])
        self.assertEqual(len(steering), 2)
        self.assertEqual(front - sum(p[0] for p in wheels if p not in steering)/4, 6)
        core = out[tuple(root['gv'][1]['core'][1][1])]
        self.assertEqual(outpal[core['state'][1]]['Properties'][1]['facing'][1], 'east')
        self.assertEqual(core['nbt'][1]['DriveModel'][1], 'truck')


if __name__ == '__main__':
    unittest.main()
