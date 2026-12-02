# DH range-bound mesh suppression

Owner: Codex, isolated D:/CodexBuilds/radar-claude-1202. Source 6419ada34.

User reports holes in multiplayer and requests that areas beyond the configured DH range render FarMesh regardless of retained DH coverage. DH 2.4.5 actual render loop uses getColumnRenderBuffers after frustum/enable filtering, so this is not a blanket database-cache ownership test. Uploaded opaque footprint coverage nevertheless is not proof of water coverage or final per-pixel visibility.

Implemented the requested hard upper radius from live DH quality config (chunks times 16). Separate DH/vanilla channels keep real vanilla ownership intact. Pending DH coverage no longer blanks all FarMesh. No save, quality, radius-setting or network-protocol changes.

Verification: [production shader](../evidence/dh-radius-20261202/dh-radius-gpu.json) 41/41 on headless Mesa; [Java atlas](../evidence/dh-radius-20261202/dh-radius-atlas.json) 384474 assertions, including mixed-owner overlap/cache invalidation. Forge build/deployment follow-up below. The attempted old-shader GPU counterexample rerun was not completed because temporary WSL dependencies were no longer present; no baseline success claimed.

Remaining: multiplayer screenshot location not retested. Interior seabed/water ownership is unchanged and not claimed fixed. This iteration follows the user's distance-bound proposal, not a complete replacement of surface ownership. Game was still connected during packaging; do not replace a running jar.
