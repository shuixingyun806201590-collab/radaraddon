# Terrain accessor runtime mapping failure

Production startup first failed at LevelRendererTerrainAccess: viewArea was absent in the SRG runtime. The subsequent Oculus entity-sorting error was downstream, so removing Oculus was not justified. The deployed jar did not contain the accessor refmap.

Direct SRG @Accessor/@Invoker with remap=false also failed the development annotation processor. Final fix a2745165a851 removes the two accessor mixins and resolves cached reflection handles with production/development names: f_109469_/viewArea and m_110866_/getRenderChunkAt. Embeddium retains its existing public compiled-section path; vanilla retains exact section-origin validation. Runtime members were checked against the actual Forge SRG client jar.

Full reobfJar + sealCores, archive CRC and deployment checks passed. Installed SHA256: 852538A09555ED358205CD50F418F1A04F8711C86208C9005428C8C4CE3CEAB6. Old jar and startup log preserved at D:/CodexBuilds/releases/0.1.7.0-20261202-terrain-access. Startup and terrain visuals remain unverified: computer control was stopped by the user; follow-up authorized replacement only.
