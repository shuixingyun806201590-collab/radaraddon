# R13.4 GPU and mesh lifecycle review

Base 1689015f4c795b832d86672d430d64455e192e4d on fix/farmesh-r10-stalls.

## Implemented
- 6f4aa77: synchronize only generation increment and READY publication. Reject late results of retired worlds, release their RenderedBuffer and return their builder; stale failure markers do not enter READY. Restore BUILDING/BUILD_SINCE/DIRTY on executor submission rejection. Release the rendered buffer if hashing it throws. No GL calls or mesh calculation under the publication gate.
- acfdaba: nonblocking fence polling preserved. Runtime exceptions during fence allocation/poll/deletion or buffer retirement are counted; affected buffers are not reused. Continue draining other buffers; log first retirement exception. This is best-effort cleanup, not a guarantee that an OpenGL driver actually deleted a resource after an exception.
- 70e3685: slot-layout config changes invalidate the mesh generation (UVs are baked into live geometry). Skip old-layout draw/upload pending tick reset; normal unchanged layout keeps existing path. Changing the setting can temporarily require rebuilding the terrain.
- 776889a: both texture images must have expected dimensions for ready(); invalidate filter cache before upload; do not acknowledge dirty rectangles when no image exists or upload throws. Reset lastFlushBytes before put and clear. An unavailable image remains pending; this does not provide complete device-loss recovery.

## Checks
22/22 source-structure assertions against final code blobs c5d6914f3a0c4966af3c39490f624ee9645688f6 (Mesh) and cc2ea88137817c78cb727f3cf284aa74b72b8582 (Colours). Four code commits, only those two files changed. No new compiled tests run this round. Full Forge compile and runtime GL fault/resize/reload checks remain required. No measured performance improvement yet.

## Next
R13.5: inspect staged VBO upload failure and BufferBuilder.RenderedBuffer ownership in exact 1.20.1 Forge runtime before attempting a release/retry (avoid double release); test generation/teardown and fence paths under actual context. Review pending dirty image recovery and buffer pool lifetime, then compile and run the matched flight acceptance. DH lock owner and seated render root cause still open; no changes to physics, gameplay, chunk tickets, or normal LOD radius/precision.
