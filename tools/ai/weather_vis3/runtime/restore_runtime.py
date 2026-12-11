#!/usr/bin/env python3
"""Restore verified upstream test dependencies; never a Forge mod build."""
import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
import hashlib
import json
from pathlib import Path
import subprocess
import tarfile
import time
import urllib.request

ROOT = Path(__file__).resolve().parents[4]


def fetch(url):
    request = urllib.request.Request(url, headers={'User-Agent': 'WX-VIS-3 dependency verification'})
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--output', type=Path, required=True)
    args = ap.parse_args()
    out = args.output.resolve()
    out.mkdir(parents=True, exist_ok=True)
    previous = json.loads((ROOT / 'tools/ai/weather_perf/reference/runtime-provenance.json').read_text())
    previous_prefix = '/workspace/scratch/723b5641ed0e/weather-perf-runtime/'
    artifacts = previous['bootstrap_artifacts'] + previous['downloaded_artifacts']

    def download(item):
        relative = item.get('relative_path') or item['path'].removeprefix(previous_prefix)
        target = out / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        data = target.read_bytes() if target.exists() else fetch(item['url'])
        assert len(data) == item['size'], relative
        assert hashlib.sha1(data).hexdigest() == item['sha1'], relative
        assert hashlib.sha256(data).hexdigest() == item['sha256'], relative
        if not target.exists():
            target.write_bytes(data)
        return {'path': relative, 'sha1': item['sha1'], 'sha256': item['sha256'], 'size': len(data), 'verified': True}

    def jdk():
        api = 'https://api.adoptium.net/v3/assets/latest/17/hotspot?architecture=x64&image_type=jdk&jvm_impl=hotspot&os=linux&vendor=eclipse'
        entries = json.loads(fetch(api))
        entry = entries[0]
        package = entry['binary']['package']
        archive = out / package['name']
        data = archive.read_bytes() if archive.exists() else fetch(package['link'])
        assert len(data) == package['size']
        assert hashlib.sha256(data).hexdigest() == package['checksum']
        if not archive.exists():
            archive.write_bytes(data)
        destination = out / 'jdk'
        destination.mkdir(exist_ok=True)
        with tarfile.open(archive) as tar:
            tar.extractall(destination, filter='data')
        candidates = list(destination.glob('*/bin/javac'))
        assert len(candidates) == 1
        home = candidates[0].parent.parent
        record = {'api': api, 'version': entry['version'], 'package': package, 'home': str(home), 'sha256_verified': True}
        (out / 'jdk-provenance.json').write_text(json.dumps(record, indent=2) + '\n')
        (out / 'jdk-home.txt').write_text(str(home) + '\n')
        print('JDK17 ready: ' + str(home), flush=True)
        return record

    records = []
    errors = []
    with ThreadPoolExecutor(max_workers=8) as pool:
        jobs = {pool.submit(download, item): item['url'] for item in artifacts}
        jdk_job = pool.submit(jdk)
        for future in as_completed(jobs):
            try:
                records.append(future.result())
                if len(records) % 10 == 0:
                    print('Verified dependencies: ' + str(len(records)), flush=True)
            except Exception as error:
                errors.append({'url': jobs[future], 'error': repr(error)})
        try:
            jdk_record = jdk_job.result()
        except Exception as error:
            errors.append({'component': 'jdk17', 'error': repr(error)})
            jdk_record = None
    report = {'reference': 'tools/ai/weather_perf/reference/runtime-provenance.json', 'verified_artifacts': records, 'errors': errors, 'jdk': jdk_record, 'full_forge_build': False}
    (out / 'restore-results.json').write_text(json.dumps(report, indent=2) + '\n')
    if errors:
        print(json.dumps(errors), flush=True)
        raise SystemExit(1)
    old_command = json.loads((ROOT / 'tools/ai/weather_perf/reference/remap-provenance.json').read_text())['command']
    command = [str(Path(jdk_record['home']) / 'bin/java')] + [s.replace(previous_prefix, str(out) + '/') for s in old_command[1:]]
    start = time.monotonic()
    with (out / 'remap.log').open('w') as log:
        result = subprocess.run(command, stdout=log, stderr=subprocess.STDOUT)
    target = out / 'client-mojmap-1.20.1.jar'
    report['remap'] = {'command': command, 'exit_code': result.returncode, 'elapsed_seconds': time.monotonic() - start}
    if result.returncode == 0:
        data = target.read_bytes()
        report['remap']['sha256'] = hashlib.sha256(data).hexdigest()
        report['remap']['size'] = len(data)
        libraries = [str(out / item['relative_path']) for item in previous['downloaded_artifacts'] if item['kind'] == 'library']
        (out / 'classpath.txt').write_text(':'.join([str(target), *libraries]) + '\n')
        report['classpath_entries'] = 1 + len(libraries)
    (out / 'restore-results.json').write_text(json.dumps(report, indent=2) + '\n')
    print('Remap exit: ' + str(result.returncode), flush=True)
    raise SystemExit(result.returncode)


if __name__ == '__main__':
    main()
