"""Load the actual GLBs and verify hierarchy, fixed pivots, reversible controls and screenshots."""
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import hashlib
import json
import math
from pathlib import Path
import shutil
from threading import Thread
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent


class QuietHandler(SimpleHTTPRequestHandler):
    def log_message(self, *_):
        pass


def close(a, b, tolerance=1e-6):
    return math.dist(a, b) <= tolerance


def same_rotation(a, b):
    return close(a, b) or close(a, [-v for v in b])


def pose_equal(a, b):
    return close(a['position'], b['position']) and same_rotation(a['quaternion'], b['quaternion'])


def main():
    (ROOT / 'previews').mkdir(exist_ok=True)
    server = ThreadingHTTPServer(('127.0.0.1', 0), partial(QuietHandler, directory=str(ROOT)))
    Thread(target=server.serve_forever, daemon=True).start()
    try:
        with sync_playwright() as p:
            executable = shutil.which('chromium') or shutil.which('chromium-browser')
            launch = {'headless':True, 'args':['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader']}
            if executable:
                launch['executable_path'] = executable
            browser = p.chromium.launch(**launch)
            page = browser.new_page(viewport={'width':1600,'height':1000}, device_scale_factor=1)
            def screenshot(filename, full_page=False):
                page.screenshot(path=str(ROOT / 'previews' / filename), full_page=full_page, animations='disabled')
            errors, loads = [], []
            page.on('pageerror', lambda error: errors.append(str(error)))
            page.on('console', lambda message: errors.append(message.text) if message.type == 'error' else None)
            page.on('response', lambda response: loads.append({'file':response.url.rsplit('/',1)[-1],'status':response.status}) if response.url.endswith('.glb') else None)
            page.goto(f'http://127.0.0.1:{server.server_port}/preview.html', wait_until='networkidle')
            page.wait_for_function('window.searamReady === true', timeout=60000)
            materials = page.evaluate('window.reviewMaterials()')
            assert all(materials.values()), materials
            assert all(not material['transparent'] and material['depthWrite'] for entries in materials.values() for material in entries), 'Opaque textured surfaces must write depth; BLEND causes false tube intersections'
            zero = page.evaluate('window.reviewPose(0,0)')
            assert len(zero['slots']) == len(zero['caps']) == 11
            assert [slot['name'] for slot in zero['slots']] == [f'slot_{i:02}' for i in range(1,12)]
            assert [cap['name'] for cap in zero['caps']] == [f'cap_{i:02}' for i in range(1,12)]
            assert zero['nodes']['base']['parent'] == zero['nodes']['yaw']['parent'] == 'SEA_RAM'
            assert zero['nodes']['radar']['parent'] == zero['nodes']['pitch']['parent'] == 'yaw'
            assert all(node['parent'] == 'launcher_pitch' for kind in ['slots','caps'] for node in zero[kind])
            row_heights = sorted({round(slot['position'][1],5) for slot in zero['slots']},reverse=True)
            row_counts = [sum(round(slot['position'][1],5) == height for slot in zero['slots']) for height in row_heights]
            assert row_counts == [4,3,4], row_counts
            # Exercise the visible sliders, not just the testing hooks.
            page.locator('#yaw').evaluate("element => { element.value = '90'; element.dispatchEvent(new Event('input', {bubbles:true})); }")
            turned = page.evaluate('window.reviewSnapshot()')
            assert turned['yaw'] == 90
            assert pose_equal(zero['nodes']['base'], turned['nodes']['base']), 'Yaw must not move the base'
            assert not same_rotation(zero['nodes']['yaw']['quaternion'], turned['nodes']['yaw']['quaternion'])
            assert not same_rotation(zero['nodes']['radar']['quaternion'], turned['nodes']['radar']['quaternion']), 'Radar must follow yaw'
            pivot = zero['nodes']['yaw']['position']
            for before, after in zip(zero['caps'], turned['caps']):
                delta = [before['position'][i] - pivot[i] for i in range(3)]
                expected = [pivot[0] + delta[2], pivot[1] + delta[1], pivot[2] - delta[0]]
                assert close(expected, after['position']), 'Yaw must turn around world vertical'
            page.locator('#pitch').evaluate("element => { element.value = '60'; element.dispatchEvent(new Event('input', {bubbles:true})); }")
            elevated = page.evaluate('window.reviewSnapshot()')
            assert elevated['pitch'] == 60
            assert pose_equal(turned['nodes']['base'], elevated['nodes']['base'])
            assert pose_equal(turned['nodes']['radar'], elevated['nodes']['radar']), 'Pitch must not tilt radar'
            assert close(turned['nodes']['pitch']['position'], elevated['nodes']['pitch']['position']), 'Launcher hinge must stay fixed'
            assert not same_rotation(turned['nodes']['pitch']['quaternion'], elevated['nodes']['pitch']['quaternion'])
            assert any(not close(a['position'], b['position']) for a,b in zip(turned['caps'], elevated['caps'])), 'Caps must follow the launcher'
            assert sum(c['position'][1] for c in elevated['caps']) > sum(c['position'][1] for c in turned['caps']), 'Positive pitch must raise the launcher front'
            screenshot('browser_elevated.png')
            page.evaluate('window.reviewPose(0,35)')
            screenshot('browser_pitch35.png')
            # Full endpoints and back-drag must reconstruct the same transforms, without cumulative rotations.
            for yaw, pitch in [(-180,0), (180,60), (-37,24), (0,0)]:
                page.evaluate('([y,p]) => window.reviewPose(y,p)', [yaw,pitch])
            restored = page.evaluate('window.reviewSnapshot()')
            assert all(pose_equal(zero['nodes'][name], restored['nodes'][name]) for name in zero['nodes'])
            assert all(pose_equal(a,b) for kind in ['slots','caps'] for a,b in zip(zero[kind],restored[kind]))
            for view in ['front','side','rear','hero']:
                page.click('#' + view); page.wait_for_timeout(180)
                screenshot(f'browser_{view}.png')
            page.check('#wire')
            assert page.evaluate('window.reviewSnapshot().wireframe')
            screenshot('browser_wireframe.png')
            page.uncheck('#wire')
            page.click('[data-model="source"]'); page.wait_for_timeout(180)
            source = page.evaluate('window.reviewSnapshot()')
            assert source['model'] == 'source' and page.locator('#yaw').is_disabled()
            screenshot('browser_source_ciws.png')
            page.click('[data-model="searam"]'); page.click('#reset')
            assert not page.locator('#yaw').is_disabled()
            # Clean presentation plate from the actual GLB; UI suppression exists only in this test page session.
            page.uncheck('#grid')
            page.set_viewport_size({'width':1400,'height':1200})
            clean_style = page.add_style_tag(content='header, aside, footer, #modeBadge { display:none !important; } #stage { position:fixed !important; inset:0 !important; width:auto !important; height:auto !important; }')
            page.evaluate("window.dispatchEvent(new Event('resize')); window.reviewView('hero')")
            page.wait_for_timeout(250)
            screenshot('searam_clean.png')
            clean_style.evaluate('element => element.remove()')
            page.check('#grid')
            # Resize after load: camera fitting must follow the actual stage, including the narrow desktop layout.
            page.set_viewport_size({'width':600,'height':1000}); page.wait_for_timeout(250)
            assert all(abs(point[0]) <= 1 and abs(point[1]) <= 1 for point in page.evaluate('window.reviewFraming()'))
            screenshot('browser_narrow.png')
            page.set_viewport_size({'width':390,'height':844}); page.wait_for_timeout(250)
            assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')
            assert all(abs(point[0]) <= 1 and abs(point[1]) <= 1 for point in page.evaluate('window.reviewFraming()'))
            screenshot('browser_mobile.png',full_page=True)
            assert {r['file'] for r in loads} == {'searam.glb','source_ciws.glb'} and all(r['status'] == 200 for r in loads), loads
            assert not errors, errors
            hashes = {name:hashlib.sha256((ROOT/name).read_bytes()).hexdigest() for name in ('searam.glb','source_ciws.glb','viewer_app.js','preview.html')}
            result = {'pass':True,'glb_loads':loads,'asset_sha256':hashes,'slots':11,'caps':11,'slot_rows':row_counts,
                      'opaque_depth_writing_materials':materials,
                      'base_fixed_under_yaw':True,'radar_fixed_under_pitch':True,'launcher_hinge_fixed':True,
                      'scrub_back_reversible':True,'model_switch_and_camera_controls':'PASS',
                      'responsive_model_framing':'PASS',
                      'clean_glb_preview':'previews/searam_clean.png',
                      'poses':{'zero':zero,'yaw_90':turned,'yaw_90_pitch_60':elevated,'restored':restored},
                      'source_model':source,'page_errors':errors}
            (ROOT / 'browser_validation.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
            print(json.dumps({k:v for k,v in result.items() if k not in ('poses','source_model')},ensure_ascii=False,indent=2))
            browser.close()
    finally:
        server.shutdown(); server.server_close()


if __name__ == '__main__':
    main()
