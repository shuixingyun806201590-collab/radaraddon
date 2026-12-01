// Read-only recomputation of the four user recordings. No game or profiler launch.
import { readFile } from 'node:fs/promises';
import { gunzipSync } from 'node:zlib';
import { createHash } from 'node:crypto';
const manifest = JSON.parse(await readFile(new URL('analysis.json', import.meta.url), 'utf8'));
const mean = a => a.reduce((sum, value) => sum + value, 0) / a.length;
function stats(rows) {
  const values = rows.map(row => row.whole_ms).sort((a, b) => a - b);
  const n = values.length;
  const slowCount = Math.max(1, Math.round(n * .01));
  return {
    n, meanMs: mean(values), fps: 1000 / mean(values),
    low: 1000 / mean(values.slice(-slowCount)),
    p99: values[Math.ceil(n * .99) - 1], max: values[n - 1],
    over33: values.filter(x => x > 33.3).length,
    over50: values.filter(x => x > 50).length,
  };
}
for (const run of manifest.runs) {
  const raw = gunzipSync(await readFile(new URL(`farmesh-flight-${run.id}-frames.csv.gz`, import.meta.url)));
  if (createHash('sha256').update(raw).digest('hex') !== run.sourceSha256.csv) throw Error('CSV hash mismatch');
  const lines = raw.toString('utf8').trim().split(/\r?\n/);
  const header = lines.shift().split(',');
  const rows = lines.map(line => Object.fromEntries(line.split(',').map((value, i) => [header[i], value === '' ? null : Number(value)])));
  const complete = stats(rows), common = stats(rows.filter(row => row.t_ms < 10000));
  for (const key of ['n', 'meanMs', 'fps', 'low', 'p99', 'max', 'over33', 'over50']) {
    if (Math.abs(complete[key] - run.full[key]) > 1e-6 || Math.abs(common[key] - run.commonFirst10s[key]) > 1e-6) throw Error(`Mismatch: ${run.name} ${key}`);
  }
  console.log(JSON.stringify({ name: run.name, full: complete, commonFirst10s: common }));
}
