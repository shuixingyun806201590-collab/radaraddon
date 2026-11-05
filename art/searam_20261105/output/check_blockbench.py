"""Import the actual delivered BBMODEL through Blockbench Web's file chooser and exercise its own animation engine."""
from hashlib import sha256
import json
import math
from pathlib import Path
import shutil
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent
MODEL = ROOT / 'searam.bbmodel'


def close(a, b, tolerance=1e-5):
    return math.dist(a, b) <= tolerance


def same_rotation(a, b):
    return close(a, b) or close(a, [-n for n in b])


SNAPSHOT = """() => {
  const names = ['base','yaw','radar','launcher_pitch'];
  const groups = Group.all.filter(g => names.includes(g.name) || /^cap_\\d{2}$/.test(g.name));
  for (const g of groups) g.mesh.updateWorldMatrix(true, true);
  const state = g => ({name:g.name, parent:g.parent?.name || null,
    localPosition:g.mesh.position.toArray(), localQuaternion:g.mesh.quaternion.toArray(),
    position:g.mesh.getWorldPosition(new THREE.Vector3()).toArray(),
    quaternion:g.mesh.getWorldQuaternion(new THREE.Quaternion()).toArray()});
  return {time:Timeline.time, nodes:Object.fromEntries(groups.filter(g=>names.includes(g.name)).map(g=>[g.name,state(g)])),
    caps:groups.filter(g=>/^cap_\\d{2}$/.test(g.name)).sort((a,b)=>a.name.localeCompare(b.name)).map(state)};
}"""


def main():
    original_hash = sha256(MODEL.read_bytes()).hexdigest()
    (ROOT / 'previews').mkdir(exist_ok=True)
    errors = []
    with sync_playwright() as p:
        executable = shutil.which('chromium') or shutil.which('chromium-browser')
        opts = {'headless':True, 'args':['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader']}
        if executable:
            opts['executable_path'] = executable
        browser = p.chromium.launch(**opts)
        page = browser.new_page(viewport={'width':1600,'height':1000}, device_scale_factor=1)
        page.on('pageerror', lambda error: errors.append(str(error)))
        response = page.goto('https://web.blockbench.net', wait_until='domcontentloaded', timeout=45000)
        assert response and response.status == 200, 'Blockbench Web did not load successfully'
        page.wait_for_function('typeof Codecs !== "undefined" && typeof Blockbench !== "undefined"', timeout=30000)
        # The application's real Open Model action creates the file chooser and runs its installed codec.
        with page.expect_file_chooser() as chooser:
            page.get_by_text('Open Model', exact=True).click()
        chooser.value.set_files(str(MODEL))
        page.wait_for_function('typeof Project === "object" && Project && Project.name === "searam"', timeout=30000)
        page.wait_for_function('Texture.all.length === 2 && Texture.all.every(t => t.img && t.img.complete && t.img.naturalWidth > 0)', timeout=30000)
        imported = page.evaluate("""() => ({
          version:Blockbench.version, project:Project.name, format:Format.id,
          elements:Outliner.elements.length, meshes:Mesh.all.length,
          groups:Group.all.map(g=>({name:g.name,parent:g.parent?.name || null})),
          textures:Texture.all.map(t=>({name:t.name,width:t.width,height:t.height,error:t.error,
            imageWidth:t.img.naturalWidth,imageHeight:t.img.naturalHeight})),
          animations:Animation.all.map(a=>({name:a.name,length:a.length,
            animators:Object.values(a.animators).map(b=>({name:b.name,keyframes:b.keyframes.length}))}))
        })""")
        assert imported['elements'] == imported['meshes'] == 123, imported
        assert len(imported['textures']) == 2 and all(t['error'] == 0 for t in imported['textures'])
        groups = {g['name']:g['parent'] for g in imported['groups']}
        assert groups['base'] == groups['yaw'] == 'SEA_RAM'
        assert groups['radar'] == groups['launcher_pitch'] == 'yaw'
        for i in range(1,12):
            assert groups[f'slot_{i:02}'] == groups[f'cap_{i:02}'] == 'launcher_pitch'
        assert len([name for name in groups if name.startswith('slot_')]) == 11
        assert len([name for name in groups if name.startswith('cap_')]) == 11
        assert len(imported['animations']) == 1 and imported['animations'][0]['name'] == 'aim_demo'
        assert {a['name'] for a in imported['animations'][0]['animators']} == {'yaw','launcher_pitch'}

        # Existing Blockbench UI actions select the imported clip and preview it; no project state is fabricated.
        page.evaluate("Modes.options.animate.select(); Animation.all.find(a => a.name === 'aim_demo').select();")
        page.wait_for_function('Modes.selected.id === "animate" && Animation.selected?.name === "aim_demo"')
        page.evaluate('Timeline.setTime(0); Animator.preview();')
        zero = page.evaluate(SNAPSHOT)
        page.evaluate('Timeline.start();')
        page.wait_for_function('Timeline.time > 0.2', timeout=15000)
        page.evaluate('Timeline.pause();')
        played = page.evaluate(SNAPSHOT)
        assert played['time'] > zero['time'], 'Blockbench playback did not advance'
        assert not same_rotation(zero['nodes']['launcher_pitch']['localQuaternion'], played['nodes']['launcher_pitch']['localQuaternion'])
        samples = {'0':zero}
        for time in [2,4,6,0]:
            page.evaluate('(time) => { Timeline.setTime(time); Animator.preview(); }', time)
            samples[str(time)] = page.evaluate(SNAPSHOT)
        for key in ['2','4','6']:
            pose = samples[key]
            assert close(zero['nodes']['base']['position'], pose['nodes']['base']['position'])
            assert same_rotation(zero['nodes']['base']['quaternion'], pose['nodes']['base']['quaternion'])
            assert same_rotation(zero['nodes']['radar']['localQuaternion'], pose['nodes']['radar']['localQuaternion']), 'Radar must not inherit launcher pitch'
            assert close(zero['nodes']['launcher_pitch']['localPosition'], pose['nodes']['launcher_pitch']['localPosition']), 'Launcher pivot moved'
        for key in ['2','4']:
            assert sum(c['position'][1] for c in samples[key]['caps']) > sum(c['position'][1] for c in zero['caps']), 'Imported positive elevation points downward'
        restored = samples['0']
        assert all(same_rotation(zero['nodes'][n]['quaternion'], restored['nodes'][n]['quaternion']) for n in zero['nodes'])

        # Center the camera on real imported mesh bounds and leave the imported clip visible in Animate mode.
        page.evaluate("""() => {
          Timeline.setTime(2); Animator.preview();
          const bounds = new THREE.Box3();
          for (const mesh of Mesh.all) bounds.expandByObject(mesh.mesh);
          const center = bounds.getCenter(new THREE.Vector3());
          const radius = bounds.getSize(new THREE.Vector3()).length() / 2;
          const preview = Preview.selected;
          const distance = radius / Math.sin(THREE.MathUtils.degToRad(25)) * 1.22;
          const position = center.clone().add(new THREE.Vector3(1,.45,-1.35).normalize().multiplyScalar(distance));
          preview.loadAnglePreset({position:position.toArray(),target:center.toArray(),projection:'perspective',fov:50});
          preview.controls.update(); preview.render();
          for (const group of Group.all) if (['SEA_RAM','yaw','launcher_pitch'].includes(group.name)) group.isOpen = true;
        }""")
        page.wait_for_timeout(1200)
        assert 'aim_demo' in page.locator('body').inner_text(), 'Imported animation is not visible in the interface'
        screenshot = ROOT / 'previews/blockbench_import.png'
        page.screenshot(path=str(screenshot))
        assert sha256(MODEL.read_bytes()).hexdigest() == original_hash, 'Model bytes changed during validation'
        assert not errors, errors
        result = {'pass':True,'url':page.url,'http_status':response.status,'import_method':'Open Model file chooser; unmodified Blockbench Web codec',
                  'model_sha256':original_hash,'model_file':MODEL.name,'imported':imported,
                  'actual_playback':{'advanced':True,'sample':played},'samples':samples,
                  'fixed_base':True,'radar_independent_of_pitch':True,'fixed_launcher_pivot':True,'elevation_points_up':True,'reversible_scrubbing':True,
                  'screenshot':'previews/blockbench_import.png','page_errors':errors}
        (ROOT/'blockbench_validation.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
        print(json.dumps({'pass':True,'Blockbench':imported['version'],'meshes':imported['meshes'],'textures':len(imported['textures']),
                          'slots':11,'caps':11,'animation':'aim_demo','actual_playback':True,'errors':errors},ensure_ascii=False,indent=2))
        browser.close()


if __name__ == '__main__':
    main()
