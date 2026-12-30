package com.yourname.radaraddon.dhground;

import net.minecraftforge.common.ForgeConfigSpec;
import com.yourname.radaraddon.vessel.VesselRange;

/**
 * PL-024 B: rough ground far ahead of a fast aircraft, drawn by Distant Horizons on the client
 * (config/radaraddon-dhground.toml; the same file on both ends, each end reads its own part).
 */
public final class DhGroundConfig {
	public static final String FILE = "radaraddon-dhground.toml";
	public static final ForgeConfigSpec SPEC;
	private static final ForgeConfigSpec.BooleanValue VOLUME_CLOUDS;
    private static final ForgeConfigSpec.IntValue CLOUD_QUALITY;
    private static final ForgeConfigSpec.IntValue VS_QUALITY, VS_SWITCH;
	private static final ForgeConfigSpec.ConfigValue<String> TERRAIN_MODE;
	private static final ForgeConfigSpec.IntValue POI_RADIUS;
	private static final ForgeConfigSpec.BooleanValue MESH_OBJECTS;
	private static final ForgeConfigSpec.IntValue MESH_OBJECTS_RADIUS;
	private static final ForgeConfigSpec.BooleanValue MESH_OBJECTS_GENERATE, MESH_OBJECTS_WONDER_ONLY, MESH_OBJECTS_DH_IMPORT, MESH_OBJECTS_CITIES;
	private static final ForgeConfigSpec.IntValue MESH_OBJECTS_GENERATION_CONCURRENCY, MESH_OBJECTS_PREPARE_INTERVAL_TICKS;
	private static final ForgeConfigSpec.BooleanValue MESH_VISUAL_UPGRADE, MESH_PLAN_PROXIES, MESH_PLAN_LIGHTS;
	private static final ForgeConfigSpec.BooleanValue MESH_POLISH, MESH_FOREST_BELTS, MESH_PLAN_ROADS, MESH_PLAN_BUILDINGS;
	private static final ForgeConfigSpec.DoubleValue MESH_PLAN_BRIGHTNESS;
	private static final ForgeConfigSpec.DoubleValue MESH_OBJECTS_GENERATION_MAX_MSPT;
	private static final ForgeConfigSpec.BooleanValue MESH_CURVATURE, MESH_SKY, PREFETCH_AHEAD, MESH_TEXTURE_SLOTS, VERIFY_COLUMN_CACHE, SERVER_ON, CLIENT_ON, CLIENT_LOG, MESH, MESH_DETAIL, HORIZON_DISK, MESH_HOLE_LOG;
	public static final int DEFAULT_PLANET_KM = 5000;
	private static final ForgeConfigSpec.BooleanValue MESH_PLANET_3000_MIGRATED, MESH_PLANET_5000_MIGRATED;
	private static final ForgeConfigSpec.IntValue MESH_KM, MESH_CELLS, MESH_PLANET_KM, MESH_CLOUD_Y, MESH_DISK_MB;
	private static final ForgeConfigSpec.IntValue PER_SECOND, THREADS, RANGE, MIN_SPEED, HALF, AHEAD, CONFIG_VERSION;
	private static final ForgeConfigSpec.ConfigValue<String> MESH_WITH_SHADERS, MESH_SHADER_CLOUDS;
	private static final ForgeConfigSpec.BooleanValue MESH_ATMOSPHERE, MESH_PACK_ATMOSPHERE;
	private static final ForgeConfigSpec.BooleanValue MESH_SHADER_DIAG, MESH_ART, MESH_ART_SKY, MESH_ART_CLOUD_SHADOWS, MESH_CLOUDS, MESH_TRUTH, MESH_FINAL_DENSITY, MESH_FINAL_DENSITY_COAST, MESH_TRUTH_HEIGHTS, MESH_ADAPTIVE, MESH_DH_DATA, MESH_SHADER_WEATHER_TONE, MESH_SHARED_CLIMATE, MESH_BIOME_LATTICE4, MESH_CLIMATE_LERP, MESH_CLIMATE_CHECK, MESH_CORNER_CURVE, MESH_ART_LIGHT, MESH_DH_COVER, MESH_COMPOSITE, MESH_ART_AO, MESH_WATER_OPTICS, MESH_PUT_QUOTA, MESH_BATCH_UPLOAD, MESH_YIELD_DH, MESH_DH_DATA_MP, MESH_YIELD_LOADED;
	private static ForgeConfigSpec.IntValue MESH_DH_REACH_MP;
	private static final ForgeConfigSpec.DoubleValue MESH_SHADER_BRIGHTNESS, MESH_SHADER_SATURATION, MESH_SHADER_CONTRAST, MESH_SHADER_WARMTH, MESH_SHADER_SUN, MESH_SHADER_SKY, MESH_SHADER_FLOOR, MESH_SHADER_HAZE, MESH_SHADER_EDGE_BLUR;
	private static final ForgeConfigSpec.DoubleValue FAR_KM, SIDE_KM, FINE_KM, FINE_SIDE_KM, MESH_FADE_SECONDS;

	static {
		ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
		b.push("server");
		SERVER_ON = b.comment("The server works out rough ground (a height and a biome every 16 blocks, straight from the world generator; no chunks are made or loaded) for clients that ask for it. Off: it answers nothing.").define("enabled", true);
		VERIFY_COLUMN_CACHE = b.comment("Proof mode (Fable 11-23): every height worked out twice, with and without the column cache, and compared (/radar_dhground counts columns and tiles that differ; any at all and the cache goes). Slower; off by default.").define("verifyColumnCache", false);
		PREFETCH_AHEAD = b.comment("FAR-MESH: for a fast player whose client draws the mesh, the tiles about where it will be 2 and 4 s on (its finest three tiers) are made while the tile threads are idle, before it asks; nothing more is sent. Off by default: on the container bench (one CPU shared by server and client) it made tiles 30% slower and nothing nearer sharper (round 9); to be tried on a machine with cores to spare.").define("prefetchAhead", false);
		PER_SECOND = b.comment("Tiles (8 x 8 cells of any tier, about 350 bytes) worked out and sent to one player in a second at the most.").defineInRange("tilesPerSecond", 200, 4, 400);
		CONFIG_VERSION = b.comment("Which defaults this file was last brought up to (user 11-24: a file from before kept threads 2 and tilesPerSecond 60, the far mesh starved). Under 2: threads 2 becomes 0 (by the machine) and tilesPerSecond 60 or 100 becomes 200; under 3 (11-25): meshFinalDensity false becomes true; under 4 (0.1.6.9): meshClouds false becomes true; under 5 (0.1.6.9): meshTruthHeights and meshAdaptive false become true, meshWithShaders off becomes after; once each, then 5. A value you set yourself otherwise is kept.").defineInRange("configVersion", 0, 0, 1000);
		THREADS = b.comment("Threads that work them out; 0 = by the machine (Fable 11-24): a quarter of its cores, at least 2, at most 8. While the server's ticks run long (over 45 ms on average) half of them wait, back when under 35.").defineInRange("threads", 0, 0, 8);
		MESH_TRUTH = b.comment("FAR-MESH (Fable 11-24): where the mesh's tiles lie over loaded chunks, their colours are the world's own tops (map colours: snow, ice, stone, sand, what players built; woods by their leaves), read on the server thread within 0.5 ms a tick, never loading a chunk; a tile that gains them is sent again (at most 8 a second a player). Kept while the server runs (bounded): after a restart, or far off, the rules' colours.").define("meshTruth", false);
		MESH_FINAL_DENSITY = b.comment("FAR-MESH (11-24 height profile: the ground 4-6 blocks low, 13 on coarse points, snowy shores under the sea): the heights from the generator's final density (as chunks are made; slower): looked down from 40 over its rough first guess (the final density has caves: not halved). On since 11-25 (v7 corner sampling, FM2-2 bench: a tile 12.0 ms against 11.5 with the coast band only, t0 mesh height p95 on ridges 8.9 against 20.8, river valleys 2.4 against 10.3); off: the coast band (meshFinalDensityCoast) or the rough guess.").define("meshFinalDensity", true);
		MESH_TRUTH_HEIGHTS = b.comment("FAR-MESH FM2-1b (11-25): where chunks are loaded, the mesh's sample columns' true ground and water (trees passed over, bridges and floating islands not taken for the ground) read on the server thread within the truth budget (0.5 ms a tick), never loading a chunk; laid into the tiles sent and sent as columns to the clients that have those tiles. Off until the bench has it.").define("meshTruthHeights", true);
		MESH_ADAPTIVE = b.comment("FAR-MESH FM2-1b adaptive cells (11-25): the finest tier's cells split in four where the ground is more than 2 blocks off them or land and sea meet in them, drawn without cracks (DhGroundSplit); the server does it only while not too busy (status: adaptive cells). Needs the same mod on both sides. Off until the bench has it.").define("meshAdaptive", true);
		MESH_DH_DATA = b.comment("FAR-MESH FM2-1b, Distant Horizons' data (0.1.6.9): past the loaded chunks the mesh's sample columns' ground and water read from what Distant Horizons has stored there (its own data, by its public API, on a thread of its own; nothing generated for it), under the loaded world's true columns and over the worked-out noise. Client side; only with meshTruthHeights and Distant Horizons installed. Not yet verified in a full game.").define("meshDhData", true);
		MESH_FINAL_DENSITY_COAST = b.comment("FAR-MESH (11-24: low flat islands sank under the sea with the rough guess): the final density looked down from over the rough guess only where that guess is within 24 blocks of the sea (shores, low islands, shallow sea), the rough guess elsewhere. Of no effect while meshFinalDensity is on (that does every column). Bench 11-24 (seed 12345, 40 shore tiles): shore land drawn as sea 43% -> 5%, the shore's shift median 5.8 -> 1.4 blocks, p95 64 -> 7.6 (the same as meshFinalDensity); CPU a tile on a 120 m/s flight +2.3 ms (meshFinalDensity +3.5).").define("meshFinalDensityCoast", true);
		MESH_SHARED_CLIMATE = b.comment("FAR-MESH (Fable 11-24, a biome ask 135 us): the biome asks' climate functions share one column cache (continents, erosion, ridges worked out once a column for all six, as vanilla's chunk making does). Off: the generator's sampler as is. Off by default: the bench (11-24) saw no gain (18.1 against 17.4 us an ask).").define("meshSharedClimate", false);
		MESH_BIOME_LATTICE4 = b.comment("FAR-MESH comparison only (Fable 11-24: a coarser biome edge is a lower setting): biomes asked every fourth sample first. Off.").define("meshBiomeLattice4", false);
		MESH_CLIMATE_LERP = b.comment("FAR-MESH (Fable 11-24): the climate sampler run on a sparse lattice a tile, each colour sample's six climate values interpolated from it and its biome looked up from them (each sample its own biome; a sample's edge moves far less than a sample). Off until the bench has the agreement.").define("meshClimateLerp", false);
		MESH_CLIMATE_CHECK = b.comment("FAR-MESH bench: with meshClimateLerp, every sample asked exactly too and the agreement counted in /radar_dhground (slow).").define("meshClimateCheck", false);
		RANGE = b.comment("A player is answered only for ground within this many blocks of where it (or the ship that carries it) is.").defineInRange("rangeBlocks", 6144, 512, 32768);
		b.pop();
		b.push("objects");
		MESH_OBJECTS = b.comment("FarMesh world details: retain real roofs, walls, tree trunks and leaves with materials and light, and draw distance-dependent LODs beyond actual vanilla/DH coverage. Both ends may disable it. Data, workers, transfer and GPU uploads are bounded.").define("meshObjects", true);
		MESH_OBJECTS_RADIUS = b.comment("Horizontal reach in blocks for FarMesh world details. Client requests are capped by the server. Fine details are kept near the viewer; farther data uses coarser geometry. Unknown data stays distinct from complete empty terrain.").defineInRange("meshObjectsRadius", 2048, 256, 4096);
		MESH_OBJECTS_GENERATE = b.comment("Server: prepare real terrain beyond loaded chunks for subscribed FarMesh viewers, using bounded asynchronous non-ticking chunk requests. Uses this world's actual generator and saves its results; existing data is reused. Stops starting work while the server is busy. Independent of the old rough-height sampler.").define("meshObjectsGenerate", true);
		MESH_OBJECTS_GENERATION_CONCURRENCY = b.comment("Maximum simultaneous FarMesh terrain preparation requests across all dimensions and viewers. A prepared chunk is released after its immutable snapshot is captured or its lease expires.").defineInRange("meshObjectsGenerationConcurrency", 2, 1, 4);
		MESH_OBJECTS_GENERATION_MAX_MSPT = b.comment("Do not start background FarMesh terrain generation while the server's average tick time exceeds this many milliseconds. Existing work is drained and leases still expire.").defineInRange("meshObjectsGenerationMaxMspt", 35.0, 10.0, 45.0);
		MESH_OBJECTS_DH_IMPORT = b.comment("Client: read complete already available Distant Horizons columns, including materials and light, on a dedicated bounded worker. Does not write DH settings or its database. Unsupported APIs or a stuck query disable this source without blocking rendering.").define("meshObjectsDhImport", true);
		MESH_OBJECTS_CITIES = b.comment("Allow existing campaign city preparation and construction to progress for nearby subscribed FarMesh viewers before they physically reach the city. Uses the city's real protected/journaled plan and existing work limits. Requires meshObjectsGenerate.").define("meshObjectsCities", true);
		MESH_OBJECTS_WONDER_ONLY = b.comment("Server: when a continent guide is active in the Overworld, only enqueue asynchronous background terrain preparation for unexplored chunks overlapping continent wonder massifs instead of all surrounding terrain.").define("meshObjectsGenerateWonderOnly", true);
		MESH_OBJECTS_PREPARE_INTERVAL_TICKS = b.comment("Server: minimum tick interval between draining missing FarMesh object chunks into the asynchronous preparation queue (20 ticks = 1 second).").defineInRange("meshObjectsPrepareIntervalTicks", 20, 1, 200);
		b.pop();
		b.push("client");
		CLIENT_ON = b.comment("Enable this addon's terrain extension and POI preparation requests. Independent volumetric clouds keep their own switch. Does not change Distant Horizons settings.").define("enabled", true);
		TERRAIN_MODE = b.comment("native (default): Distant Horizons owns far terrain; request bounded preparation of real campaign cities/bases, with no FarMesh terrain, object importer or rough-box fallback. Without DH, this extension stops and vanilla remains. legacy: explicitly opt into the old FarMesh/rough-box pipeline. off: stop this addon's terrain and POI requests; does not turn DH or independent clouds off. /radar_dhview native|legacy|off|status.").defineInList("terrainMode", "native", java.util.Arrays.asList("native", "legacy", "off"));
		POI_RADIUS = b.comment("Requested horizontal range in blocks for native-mode city/base preparation. Server limits also apply. This is not Distant Horizons' rendering or multiplayer synchronization distance, and never changes either setting.").defineInRange("poiRadius", 4096, 512, 16384);
		MIN_SPEED = b.comment("Speed over the ground (blocks a second) from which that happens.").defineInRange("minSpeed", 30, 0, 1000);
		HALF = b.comment("The near tier (tiles of 128 blocks, cells of 16): tiles to either side of the way one flies.").defineInRange("halfWidthTiles", 6, 1, 16);
		AHEAD = b.comment("The near tier: tiles ahead.").defineInRange("aheadTiles", 12, 2, 32);
		FINE_KM = b.comment("DH-B2-P2: the finest tier (tiles of 64 blocks, cells of 8, under and just ahead) reaches this many km ahead.").defineInRange("fineKm", 0.5, 0.1, 2.0);
		FINE_SIDE_KM = b.comment("DH-B2-P2: the finest tier reaches this many km to either side.").defineInRange("fineSideKm", 0.3, 0.05, 1.0);
		FAR_KM = b.comment("DH-B2-P2: the coarse tier (tiles of 512 blocks, cells of 64) reaches this many km ahead; the tier between (256, cells of 32) half as far. The server answers that far whatever rangeBlocks says.").defineInRange("farKm", 7.0, 2.0, 12.0);
		SIDE_KM = b.comment("DH-B2-P2: the coarse tier reaches this many km to either side; the tier between half as far. (3.0, not 3.5: over real land the boxes came to 31 700 at 3.5, over the 27 000 they may be; PL-025 7c says the coarse tier gives way first.)").defineInRange("sideKm", 3.0, 1.0, 6.0);
		MESH = b.comment("Legacy terrainMode only: draw the old FarMesh surface instead of the rough DH boxes. /radar_farmesh on selects legacy; off returns to native. Ignored in native/off mode.").define("mesh", true);
		MESH_KM = b.comment("FAR-MESH: km out to which the rings reach (the server answers that far).").defineInRange("meshKm", 64, 4, 128);
		MESH_CELLS = b.comment("FAR-MESH: each tier's ring reaches this many of its own cells from the camera.").defineInRange("meshCells", 48, 16, 256);
		HORIZON_DISK = b.comment("A sea-coloured disk at sea level far out, fading into the sky's colour, drawn right after the sky (everything else is drawn over it): the dark lower half of the vanilla sky no longer shows below the horizon past the far terrain (user 11-23). With the boxes and with the mesh.").define("horizonDisk", true);
		MESH_HOLE_LOG = b.comment("FAR-MESH evidence: every 2 s while wanted tiles are not on screen, log them with their state (also /radar_farmesh holes). Off by default.").define("meshHoleLog", false);
		MESH_TEXTURE_SLOTS = b.comment("FAR-MESH: each tile a colour block of its own (on), or by its place modulo the texture (off: the old way; two tiles could share a block and one show the other's colours, e.g. sea up a mountain; /radar_farmesh status counts it). For the bench.").define("meshTextureSlots", true);
		MESH_DETAIL = b.comment("FAR-MESH: the two nearest tiers get small bumps and colour flecks of their own (by biome), worked out on the client.").define("meshDetail", true);
		MESH_CURVATURE = b.comment("FAR-MESH (PL-025 §8 ⑨): the far ground bends down like a small planet's (meshPlanetKm), more the higher the camera (none under 500 over the sea, all from 5000): a curved horizon high up. Only with the mesh drawn.").define("meshCurvature", true);
		MESH_PLANET_KM = b.comment("FAR-MESH: artistic planet radius in km (default 5000, diameter 10000). At 50 km altitude the unshifted parabolic tangent is about 707 km away; actual mesh coverage is independent.").defineInRange("meshPlanetKm", DEFAULT_PLANET_KM, 50, 20000);
		MESH_PLANET_3000_MIGRATED = b.comment("Legacy migration marker for the former 300 km default. Retained for upgrade compatibility.").define("meshPlanet3000Migrated", false);
		MESH_PLANET_5000_MIGRATED = b.comment("One-time migration of the former 3000 km default to 5000 km. Leave true to preserve later custom choices.").define("meshPlanet5000Migrated", false);
		MESH_SKY = b.comment("FAR-MESH (⑨): high up the zenith darkens and a pale blue band of air lies along the horizon, drawn over the vanilla sky (the sky itself untouched). Only with the mesh drawn.").define("meshSky", true);
		MESH_WITH_SHADERS = b.comment("FAR-MESH with a shader pack in use (Oculus / Iris; PL-025 §8 ②B): off = the boxes Distant Horizons draws stand in (the pack shades them); after = the mesh put into the sky's pixels after the pack's composite (not lit by the pack). Off by default until tried in game.").defineInList("meshWithShaders", "after", java.util.Arrays.asList("off", "after"));
		MESH_SHADER_CLOUDS = b.comment("FAR-MESH with a shader pack, after: the pack's clouds have no depth. cover = the mesh over them; horizon = only below the horizon; blend = horizon, and where the picture is brighter than the sky the picture kept in proportion (approximate).").defineInList("meshShaderClouds", "blend", java.util.Arrays.asList("cover", "horizon", "blend"));
		MESH_ART = b.comment("FAR-MESH: the far view with an artist's air (user 11-24, War Thunder's far views): strong aerial perspective from near on (farther, paler and bluer, less colour and contrast), a haze band at the horizon instead of a hard line, a restrained palette, softer colour edges far off, the sea paler at grazing angles. Off: the look before.").define("meshArt", true);
		MESH_CORNER_CURVE = b.comment("FAR-MESH (Fable b/c 11-24, not yet seen in a game): the mesh's corners curved through the cells about them (Catmull-Rom) instead of their mean, peaks and valleys less cut down; the near tiers' bumps on gentle ground only. Server and client both.").define("meshCornerCurve", false);
		MESH_DISK_MB = b.comment("FAR-MESH disk cache (Fable 11-24 D): far ground tiles kept under the world's folder (radaraddon_farmesh), at most this many MB, the least lately used going first (0: none; freeze 11-24: off until its restart check; 1024 suggested). A world come back to has its far ground at once.").defineInRange("meshDiskCacheMB", 0, 0, 2048);
		MESH_FADE_SECONDS = b.comment("FAR-MESH (user 11-24: coarse then fine must not be seen): a tile just come grows from the coarser surface and colour into its own over this many seconds (0: at once).").defineInRange("meshFadeSeconds", 1.0, 0.0, 5.0);
		MESH_ART_SKY = b.comment("FAR-MESH meshArt (Fable 11-24 r6): a light grade over the whole sky, drawn over the vanilla sky (which is untouched): bluer-green, less saturated, paler low down, a little deeper overhead; weaker at sunrise / sunset (the glow kept). Only with meshArt, in the overworld, without a shader pack.").define("meshArtSky", true);
		MESH_ART_CLOUD_SHADOWS = b.comment("FAR-MESH meshArt (Fable 11-24 E): soft shadows of clouds, 2-4 km, drifting slowly, on the far ground (a made-up pattern, not the sky's clouds); none in rain. Only with meshArt, without a shader pack.").define("meshArtCloudShadows", true);
		MESH_DH_COVER = b.comment("FAR-MESH with Distant Horizons (Fable 11-24 (2)): after the solid blocks the mesh drawn again where DH's sections show their walls under our ground (DH's own depth compared), so those walls are covered; DH's terrain over ours and vanilla's blocks are left as they are. Only while DH draws with a depth texture.").define("meshDhCover", true);
		MESH_COMPOSITE = b.comment("FAR-MESH unified depth composite (11-25): the mesh's ground drawn after vanilla's solid/cutout layers and Distant Horizons, its water after vanilla's translucent layer, each pixel kept only where it is nearer than vanilla's and DH's depth; false: the old single pass after the sky. On by default from 0.1.6.9 (user 11-25; verified on the full-client bench standing still and for each fallback, not yet in fast flight); /radar_farmesh status says which way each frame went and why.").define("meshComposite", true);
		MESH_DH_DATA_MP = b.comment("FAR-MESH (user 12-02): on a server, read Distant Horizons' data into the mesh over its whole reach (and the macro layer from it). Off by default: on a server DH keeps only what this client has seen, coarse far off; there the columns are read only within meshDhDataServerReach of the camera, where DH has what was seen close up (a hill levelled into a runway is level there), and the macro layer is not made from DH.").define("meshDhDataOnServers", false);
		MESH_DH_REACH_MP = b.comment("FAR-MESH (user 12-02): on a server (meshDhDataOnServers false), DH's columns are read only within this many blocks of the camera (each way). 0: none.").defineInRange("meshDhDataServerReach", 1024, 0, 65536);
		MESH_YIELD_LOADED = b.comment("FAR-MESH composite (user 12-02): the mesh draws nothing inside vanilla's loaded square (less a chunk at its edge): ground there is vanilla's, and the mesh's generator heights showed hills dug away (a runway) against the sky. false: per pixel only.").define("meshYieldLoaded", true);
		MESH_YIELD_DH = b.comment("FAR-MESH composite (user 12-02): where Distant Horizons drew anything the mesh gives way whatever its height (its heights are the generator's; DH shows what was built, e.g. a levelled airfield). false: the mesh is kept wherever it is nearer than DH.").define("meshYieldToDh", true);
		MESH_PUT_QUOTA = b.comment("FAR-MESH (11-25): tiles put into the textures by a quota of time a second (as many as come, the backlog in about 2 s), wanted tiles before stand-ins; the frame's cap kept (2 ms under 50 ms frames, else max(4 ms, 2 % of the frame), 20 ms at most). false: as before, a fixed time a frame and in the order they came.").define("meshPutQuota", true);
		MESH_BATCH_UPLOAD = b.comment("FAR-MESH (11-25): the tiles put in a frame sent to the GPU together at its end, one upload for blocks near each other in a row of the texture, not up to ten a tile (slow drivers pay a lot an upload). false: each tile's at once, as before.").define("meshBatchUpload", true);
		MESH_ART_AO = b.comment("FAR-MESH: valleys darker by the ground's curvature (ambient occlusion). On by default from 0.1.6.9 (user 11-25); not yet verified in a full game.").define("meshArtAo", true);
		MESH_WATER_OPTICS = b.comment("FAR-MESH meshArt: the far water's optics (ripples, the sky reflected by Fresnel, the sun's glint). On by default from 0.1.6.9 (user 11-25), not yet verified in a full game; false: the water as the approved 11-24 freeze had it. Biome water colours and the sea bed's shading are not affected.").define("meshWaterOptics", true);
		MESH_VISUAL_UPGRADE = b.comment("Legacy FarMesh only. Improved surface lighting, seams, textures and object LOD. False also disables plan silhouettes and lights. /radar_farmesh visual true|false").define("meshVisualUpgrade", true);
		MESH_POLISH = b.comment("Legacy FarMesh detail pass. False restores the previous surfaces, haze, planning and LOD. /radar_farmesh polish true|false").define("meshPolish", true);
		MESH_FOREST_BELTS = b.comment("Sparse crowns on cached forest, riverbanks and ridges. Independent of campaign data.").define("meshForestBelts", true);
		MESH_PLAN_ROADS = b.comment("Show campaign roads and bridges when meshPlanProxies and meshPolish are enabled.").define("meshPlanRoads", true);
		MESH_PLAN_BUILDINGS = b.comment("Show campaign settlements and airports when meshPlanProxies and meshPolish are enabled.").define("meshPlanBuildings", true);
		MESH_PLAN_PROXIES = b.comment("Low detail campaign skyline, runways and road decks in uncovered FarMesh areas.").define("meshPlanProxies", true);
		MESH_PLAN_LIGHTS = b.comment("Distant dusk lights from known settlements and airfields. Independent of the daytime silhouettes.").define("meshPlanLights", true);
		MESH_PLAN_BRIGHTNESS = b.comment("Relative distant settlement light intensity. Zero disables the lights.").defineInRange("meshPlanBrightness", 1.0, 0.0, 1.5);
		MESH_ART_LIGHT = b.comment("FAR-MESH meshArt (Fable 11-24 item 2, not yet seen in a game): the land lit by the frame's own sun or moon and the sky's light (dark at night, warm low sun), not a sun fixed in the south-east.").define("meshArtLight", false);
		MESH_ATMOSPHERE = b.comment("FarMesh terrain and canopy light, soft moving shade and directional haze. Only with meshArt + meshPolish, without an active shader pack.").define("meshAtmosphere", true);
		MESH_PACK_ATMOSPHERE = b.comment("With meshWithShaders=after, add the mod's clouds, lightning and high sky after the pack. Disable the pack's own clouds to avoid two layers. Rain and snow stay with the pack.",
				"启用外部光影时建议关闭光影包自身的云层，保留包内雨雪。关闭本项可恢复原合成。").define("meshPackAtmosphere", true);
		MESH_CLOUDS = b.comment("FAR-MESH ⑩: a far cloud layer of our own past vanilla's clouds out to the mesh's edge (a made-up pattern, drifting, gone into the haze far off). Vanilla's clouds untouched. On by default from 0.1.6.9 (user 11-25), not yet verified in a full game. Only with meshArt, without a shader pack.").define("meshClouds", true);
		MESH_CLOUD_Y = b.comment("FAR-MESH ⑩: the far cloud layer's height (vanilla's clouds are at 192).").defineInRange("meshCloudY", 192, 0, 2000);
        VS_QUALITY = b.defineInRange("vsLodQuality", 2, 0, 3);
        VS_SWITCH = b.comment("Distance in blocks, rounded to 32.").defineInRange("vsLodSwitchDist", 256, 128, 1024);
        // Accept existing files without rewriting them. The lease and draw horizons must match.
        b.comment("Legacy value. Vessel range now follows the shared 2500 block limit.")
                .defineInRange("vsLodMaxDist", VesselRange.MAX, 128, 8192);
        CLOUD_QUALITY = b.comment("Client clouds: 0 economy, 1 balanced, 2 fine. Changes trace resolution, not weather or server visibility.")
                .defineInRange("cloudQuality", 1, 0, 2);
        VOLUME_CLOUDS = b.comment("Client volumetric cumulus and cloud flight, on the standard rendering pipeline.").define("volumetricClouds", true);
		MESH_SHADER_WEATHER_TONE = b.comment("FAR-MESH with a shader pack (0.1.6.9): the mesh's brightness and saturation brought to the pack's terrain by the hour and the weather (measured against BSL 8.4.02.2: more saturation in the sunset's glow, brighter at night and in rain, less saturation in rain). false: meshShaderBrightness / meshShaderSaturation alone.").define("meshShaderWeatherTone", true);
		MESH_SHADER_HAZE = b.comment("FAR-MESH with a shader pack (0.1.6.9): how far at the most the mesh goes into the pack's own haze by distance (the curve of BSL's distance fog; 0 none, 1 as the pack's terrain would: nearly all haze past 4 km). Needs meshShaderClouds = blend and meshShaderWeatherTone.").defineInRange("meshShaderHaze", 0.8, 0.0, 1.0);
		MESH_SHADER_EDGE_BLUR = b.comment("FAR-MESH with a shader pack (0.1.6.9): how wide the border between the pack's terrain and the mesh is blurred on the mesh's side (a Gaussian), as a part of the screen's height; 0 none.").defineInRange("meshShaderEdgeBlur", 0.10, 0.0, 0.25);
		MESH_SHADER_DIAG = b.comment("FAR-MESH with a shader pack, after: every 4 s read the picture back and log what the mesh covers and which depths are far (bench evidence; stalls the GPU). Off by default.").define("meshShaderDiag", false);
		MESH_SHADER_BRIGHTNESS = b.comment("FAR-MESH with a shader pack, after: the mesh's brightness times this (the pack's tone mapping is not applied to it).").defineInRange("meshShaderBrightness", 1.0, 0.2, 3.0);
		MESH_SHADER_SUN = b.comment("FAR-MESH with a shader pack, after: how strong the sun's light on the mesh is (at noon).").defineInRange("meshShaderSun", 0.62, 0.0, 2.0);
		MESH_SHADER_SKY = b.comment("FAR-MESH with a shader pack, after: how much of the sky's colour (taken from the picture) lights the mesh.").defineInRange("meshShaderSky", 0.48, 0.0, 2.0);
		MESH_SHADER_FLOOR = b.comment("FAR-MESH with a shader pack, after: the least light the mesh has from the sky by day (sunset should be darker and warmer than noon, not overcast).").defineInRange("meshShaderFloor", 0.14, 0.0, 1.0);
		MESH_SHADER_CONTRAST = b.comment("FAR-MESH with a shader pack, after: the mesh's contrast times this (about mid grey).").defineInRange("meshShaderContrast", 1.0, 0.2, 3.0);
		MESH_SHADER_WARMTH = b.comment("FAR-MESH with a shader pack, after: warmer (more red, less blue) by this much, negative cooler.").defineInRange("meshShaderWarmth", 0.0, -0.5, 0.5);
		MESH_SHADER_SATURATION = b.comment("FAR-MESH with a shader pack, after: the mesh's saturation times this (0 grey).").defineInRange("meshShaderSaturation", 1.0, 0.0, 3.0);
		CLIENT_LOG = b.comment("Every 10 seconds while flying fast (or while anything was asked or drawn), one line [DhGround] in the log: what was asked, answered, drawn and taken away, and why nothing is asked if so.").define("logSummary", true);
		b.pop();
		SPEC = b.build();
	}

	private DhGroundConfig() {
	}

	private static boolean on(ForgeConfigSpec.BooleanValue v, boolean or) {
		try {
			return v.get();
		} catch (IllegalStateException e) {
			return or;
		}
	}

	private static int of(ForgeConfigSpec.IntValue v, int or) {
		try {
			return v.get();
		} catch (IllegalStateException e) {
			return or;
		}
	}

	public static boolean prefetchAhead() {
		return on(PREFETCH_AHEAD, false);
	}

	public static boolean verifyColumnCache() {
		return on(VERIFY_COLUMN_CACHE, false);
	}

	public static boolean server() {
		return on(SERVER_ON, true);
	}

	public static boolean client() {
		return on(CLIENT_ON, true);
	}

	public static String terrainMode() {
		try {
			String mode = TERRAIN_MODE.get();
			return "legacy".equals(mode) || "off".equals(mode) ? mode : "native";
		} catch (IllegalStateException notLoaded) {
			return "native";
		}
	}

	public static boolean nativeTerrain() { return client() && "native".equals(terrainMode()); }
	public static boolean legacyTerrain() { return client() && "legacy".equals(terrainMode()); }
	public static int poiRadius() { return Math.max(512, Math.min(16384, of(POI_RADIUS, 4096))); }

	/** A mode selection never writes DH's configuration or the independent cloud switch. */
	public static void setTerrainMode(String mode) {
		if (!"native".equals(mode) && !"legacy".equals(mode) && !"off".equals(mode))
			throw new IllegalArgumentException("Unknown terrain mode: " + mode);
		try {
			TERRAIN_MODE.set(mode);
			if ("legacy".equals(mode)) MESH.set(true);
			SPEC.save();
		} catch (IllegalStateException notLoaded) {
			// Forge has not loaded this side's config yet.
		}
	}

	public static boolean mesh() {
		return on(MESH, true);
	}

	public static boolean meshObjects() {
		return on(MESH_OBJECTS, true);
	}

	public static int meshObjectsRadius() {
		return Math.max(256, Math.min(4096, of(MESH_OBJECTS_RADIUS, 2048)));
	}

	public static boolean meshObjectsGenerate() { return on(MESH_OBJECTS_GENERATE, true); }
	public static boolean meshObjectsDhImport() { return on(MESH_OBJECTS_DH_IMPORT, true); }
	public static boolean meshObjectsCities() { return on(MESH_OBJECTS_CITIES, true); }
	public static int meshObjectsGenerationConcurrency() { return Math.max(1, Math.min(4, of(MESH_OBJECTS_GENERATION_CONCURRENCY, 2))); }
	public static double meshObjectsGenerationMaxMspt() { return Math.max(10.0, Math.min(45.0, of(MESH_OBJECTS_GENERATION_MAX_MSPT, 35.0))); }
	public static boolean meshObjectsGenerateWonderOnly() { return on(MESH_OBJECTS_WONDER_ONLY, true); }
	public static int meshObjectsPrepareIntervalTicks() { return Math.max(1, Math.min(200, of(MESH_OBJECTS_PREPARE_INTERVAL_TICKS, 20))); }

	/** /radar_farmesh: switched and written back to the file. */
	public static void setMesh(boolean v) {
		try {
			MESH.set(v);
			MESH.save();
		} catch (IllegalStateException notLoaded) {
			// (no config loaded: nothing to write)
		}
	}

	public static boolean horizonDisk() {
		return on(HORIZON_DISK, true);
	}

	public static boolean meshTextureSlots() {
		return on(MESH_TEXTURE_SLOTS, true);
	}

	public static boolean meshHoleLog() {
		return on(MESH_HOLE_LOG, false);
	}

	public static int meshKm() {
		return of(MESH_KM, 64);
	}

	public static int meshCells() {
		return of(MESH_CELLS, 48);
	}

	public static boolean meshCurvature() {
		return on(MESH_CURVATURE, true);
	}

	/** Client-only visual default migration, including remote multiplayer.
	 * Do not run unrelated server config migrations or overwrite non-default radii.
	 * Return false only if Forge has not made the config available yet.
	 */
	public static boolean migratePlanetRadius() {
		try {
			if (MESH_PLANET_5000_MIGRATED.get()) return true;
			int radius = MESH_PLANET_KM.get();
			boolean legacyMigrated = MESH_PLANET_3000_MIGRATED.get();
			if (radius == 3000 || (radius == 300 && !legacyMigrated)) {
				MESH_PLANET_KM.set(DEFAULT_PLANET_KM);
			}
			MESH_PLANET_3000_MIGRATED.set(true);
			MESH_PLANET_5000_MIGRATED.set(true);
			SPEC.save();
			return true;
		} catch (IllegalStateException notLoaded) {
			return false;
		}
	}

	public static int meshPlanetKm() {
		return of(MESH_PLANET_KM, DEFAULT_PLANET_KM);
	}

	public static double meshShaderEdgeBlur() {
		try {
			return MESH_SHADER_EDGE_BLUR.get();
		} catch (IllegalStateException e) {
			return 0.10;
		}
	}

	public static double meshShaderHaze() {
		try {
			return MESH_SHADER_HAZE.get();
		} catch (IllegalStateException e) {
			return 0.8;
		}
	}

	public static boolean meshShaderWeatherTone() {
		return on(MESH_SHADER_WEATHER_TONE, true);
	}

	/** meshWithShaders = after. */
	public static boolean meshWithShaders() {
		try {
			return "after".equals(MESH_WITH_SHADERS.get());
		} catch (IllegalStateException e) {
			return true;
		}
	}

	public static String meshShaderClouds() {
		try {
			return MESH_SHADER_CLOUDS.get();
		} catch (IllegalStateException e) {
			return "blend";
		}
	}

	public static boolean meshArt() {
		return on(MESH_ART, true);
	}

	/** Every value of this config, one "path = value" a line (the self-check's; no paths or names in them). */
	public static String dump() {
		StringBuilder b = new StringBuilder();
		try {
			dump(SPEC.getValues(), "", b);
		} catch (RuntimeException e) {
			b.append("(not to be read: ").append(e).append(')');
		}
		return b.toString().trim();
	}

	private static void dump(com.electronwill.nightconfig.core.UnmodifiableConfig c, String at, StringBuilder b) {
		for (com.electronwill.nightconfig.core.UnmodifiableConfig.Entry e : c.entrySet()) {
			Object v = e.getValue();
			if (v instanceof com.electronwill.nightconfig.core.UnmodifiableConfig sub) dump(sub, at + e.getKey() + ".", b);
			else if (v instanceof ForgeConfigSpec.ConfigValue<?> cv) b.append(at).append(e.getKey()).append(" = ").append(cv.get()).append('\n');
		}
	}

	public static boolean meshPutQuota() {
		return on(MESH_PUT_QUOTA, true);
	}

	public static boolean meshBatchUpload() {
		return on(MESH_BATCH_UPLOAD, true);
	}

	public static boolean meshArtAo() {
		return on(MESH_ART_AO, true);
	}

	public static boolean meshWaterOptics() {
		return on(MESH_WATER_OPTICS, true);
	}

	public static boolean meshYieldLoaded() {
		return on(MESH_YIELD_LOADED, true);
	}

	public static boolean meshYieldToDh() {
		return on(MESH_YIELD_DH, true);
	}

	public static boolean meshComposite() {
		return on(MESH_COMPOSITE, true);
	}

	public static boolean meshDhCover() {
		return on(MESH_DH_COVER, true);
	}

	public static boolean meshVisualUpgrade() { return on(MESH_VISUAL_UPGRADE, true); }
	public static void setMeshVisualUpgrade(boolean enabled) {
		MESH_VISUAL_UPGRADE.set(enabled);
		MESH_VISUAL_UPGRADE.save();
	}
	public static boolean meshPolish() { return meshVisualUpgrade() && on(MESH_POLISH, true); }
	public static void setMeshPolish(boolean enabled) {
		MESH_POLISH.set(enabled);
		MESH_POLISH.save();
	}
	public static boolean meshForestBelts() { return meshPolish() && on(MESH_FOREST_BELTS, true); }
	public static boolean meshPlanRoads() { return meshPlanProxies() && (!meshPolish() || on(MESH_PLAN_ROADS, true)); }
	public static boolean meshPlanBuildings() { return meshPlanProxies() && (!meshPolish() || on(MESH_PLAN_BUILDINGS, true)); }
	public static boolean meshPlanProxies() { return meshVisualUpgrade() && on(MESH_PLAN_PROXIES, true); }
	public static double meshPlanBrightness() {
		return meshVisualUpgrade() && on(MESH_PLAN_LIGHTS, true)
				? Math.max(0, Math.min(1.5, of(MESH_PLAN_BRIGHTNESS, 1.0))) : 0;
	}

	public static boolean meshArtLight() {
		return on(MESH_ART_LIGHT, false);
	}

	public static boolean meshAtmosphere() { return on(MESH_ATMOSPHERE, true); }
	public static boolean meshPackAtmosphere() { return on(MESH_PACK_ATMOSPHERE, true); }

	public static boolean meshClouds() {
		return cloudsEnabled() && on(MESH_CLOUDS, true);
	}

    public static int vsLodQuality() { return of(VS_QUALITY, 2); }
    public static int vsLodSwitchDist() { return (of(VS_SWITCH, 256) + 16) / 32 * 32; }
    public static int vsLodMaxDist() { return VesselRange.MAX; }
    public static void cycleVsQuality() {
        VS_QUALITY.set((vsLodQuality() + 1) % 4);
        VS_QUALITY.save();
    }
    public static void setVsSwitch(int blocks) {
        VS_SWITCH.set(Math.max(128, Math.min(1024, (blocks + 16) / 32 * 32)));
    }
    public static void saveVsSwitch() { VS_SWITCH.save(); }
    public static int cloudQuality() { return of(CLOUD_QUALITY, 1); }
    public static void cycleCloudQuality() {
        CLOUD_QUALITY.set((cloudQuality()+1)%3);
        CLOUD_QUALITY.save();
    }
    public static boolean cloudsEnabled() { return on(VOLUME_CLOUDS, true); }
    public static void setClouds(boolean enabled) {
        VOLUME_CLOUDS.set(enabled);
        VOLUME_CLOUDS.save();
    }

	public static boolean volumeClouds() {
		return cloudsEnabled() && !Boolean.getBoolean("radar.clouds.disabled");
	}

	public static int meshCloudY() {
		return of(MESH_CLOUD_Y, 192);
	}

	public static double meshFadeSeconds() {
		try {
			return MESH_FADE_SECONDS.get();
		} catch (IllegalStateException e) {
			return 1.0;
		}
	}

	public static boolean meshClimateLerp() {
		return on(MESH_CLIMATE_LERP, false);
	}

	public static boolean meshClimateCheck() {
		return on(MESH_CLIMATE_CHECK, false);
	}

	public static boolean meshSharedClimate() {
		return on(MESH_SHARED_CLIMATE, false);
	}

	public static boolean meshBiomeLattice4() {
		return on(MESH_BIOME_LATTICE4, false);
	}

	public static boolean meshCornerCurve() {
		return on(MESH_CORNER_CURVE, false);
	}

	public static int meshDiskCacheMB() {
		try {
			return MESH_DISK_MB.get();
		} catch (IllegalStateException e) {
			return 0;
		}
	}

	public static boolean meshFinalDensity() {
		return on(MESH_FINAL_DENSITY, true);
	}

	public static boolean meshFinalDensityCoast() {
		return on(MESH_FINAL_DENSITY_COAST, true);
	}

	public static int meshDhDataServerReach() {
		try { return MESH_DH_REACH_MP.get(); } catch (IllegalStateException | NullPointerException e) { return 1024; }
	}

	public static boolean meshDhDataOnServers() {
		return on(MESH_DH_DATA_MP, false);
	}

	public static boolean meshDhData() {
		return on(MESH_DH_DATA, true);
	}

	public static boolean meshAdaptive() {
		return on(MESH_ADAPTIVE, true);
	}

	public static boolean meshTruthHeights() {
		return on(MESH_TRUTH_HEIGHTS, true);
	}

	public static boolean meshTruth() {
		return on(MESH_TRUTH, false);
	}

	public static boolean meshArtCloudShadows() {
		return on(MESH_ART_CLOUD_SHADOWS, true);
	}

	public static boolean meshArtSky() {
		return on(MESH_ART_SKY, true);
	}

	public static boolean meshShaderDiag() {
		return on(MESH_SHADER_DIAG, false);
	}

	public static double meshShaderBrightness() {
		try {
			return MESH_SHADER_BRIGHTNESS.get();
		} catch (IllegalStateException e) {
			return 1.0;
		}
	}

	public static double meshShaderSun() {
		try {
			return MESH_SHADER_SUN.get();
		} catch (IllegalStateException e) {
			return 0.62;
		}
	}

	public static double meshShaderSky() {
		try {
			return MESH_SHADER_SKY.get();
		} catch (IllegalStateException e) {
			return 0.48;
		}
	}

	public static double meshShaderFloor() {
		try {
			return MESH_SHADER_FLOOR.get();
		} catch (IllegalStateException e) {
			return 0.14;
		}
	}

	public static double meshShaderContrast() {
		try {
			return MESH_SHADER_CONTRAST.get();
		} catch (IllegalStateException e) {
			return 1.0;
		}
	}

	public static double meshShaderWarmth() {
		try {
			return MESH_SHADER_WARMTH.get();
		} catch (IllegalStateException e) {
			return 0.0;
		}
	}

	public static double meshShaderSaturation() {
		try {
			return MESH_SHADER_SATURATION.get();
		} catch (IllegalStateException e) {
			return 1.0;
		}
	}

	public static boolean meshSky() {
		return on(MESH_SKY, true);
	}

	public static boolean meshDetail() {
		return on(MESH_DETAIL, true);
	}

	public static boolean logSummary() {
		return on(CLIENT_LOG, true);
	}

	public static double farKm() {
		try {
			return FAR_KM.get();
		} catch (IllegalStateException e) {
			return 7.0;
		}
	}

	public static double sideKm() {
		try {
			return SIDE_KM.get();
		} catch (IllegalStateException e) {
			return 3.0;
		}
	}

	/** DH-B2-P2: blocks ahead of tier t's lane (never less than the tier below it). */
	public static double tierAhead(int t) {
		return tier(t, of(FINE_KM, 0.5) * 1000, ahead() * (double) DhGroundTile.SIZE, farKm() * 1000);
	}

	/** DH-B2-P2: blocks to either side of tier t's lane. */
	public static double tierHalf(int t) {
		return tier(t, of(FINE_SIDE_KM, 0.3) * 1000, half() * (double) DhGroundTile.SIZE, sideKm() * 1000);
	}

	private static double of(ForgeConfigSpec.DoubleValue v, double or) {
		try {
			return v.get();
		} catch (IllegalStateException e) {
			return or;
		}
	}

	/** Tier 0 the finest lane, 1 the near one (the old keys), 3 the far one, 2 half the far one; each at least the one below. */
	static double tier(int t, double finest, double near, double far) {
		near = Math.max(near, finest);
		far = Math.max(far, near);
		return t <= 0 ? finest : t == 1 ? near : t == 2 ? Math.max(near, far / 2) : far;
	}

	/** Tiles of all three tiers' lanes as the client's part of this file has it (the server's allowance starts with that many). */
	public static int laneTiles() {
		double[] a = new double[DhGroundTile.BLOCK_TIERS], h = new double[DhGroundTile.BLOCK_TIERS];
		for (int t = 0; t < a.length; t++) {
			a[t] = tierAhead(t);
			h[t] = tierHalf(t);
		}
		String was = laneOf;
		String now = java.util.Arrays.toString(a) + java.util.Arrays.toString(h);
		if (!now.equals(was)) {
			laneCount = DhGroundLane.tiers(0, 0, 1, 0, a, h).length;
			laneOf = now;
		}
		return laneCount;
	}

	private static volatile String laneOf;
	private static volatile int laneCount;

	public static int perSecond() {
		return of(PER_SECOND, 200);
	}

	/** The defaults this file is brought up to (CONFIG_VERSION). */
	public static final int CONFIG_NOW = 5;

	/**
	 * Once, on the server, a file from before CONFIG_NOW brought up: threads 2 (the old default) to 0, tilesPerSecond 60 or 100
	 * (old defaults) to 200; then saved with CONFIG_NOW. Returns what was changed ("" for nothing), for the log.
	 */
	public static String migrate() {
		try {
			if (CONFIG_VERSION.get() >= CONFIG_NOW) return "";
			StringBuilder done = new StringBuilder();
			if (CONFIG_VERSION.get() < 2 && THREADS.get() == 2) {
				THREADS.set(0);
				done.append(" threads 2 -> 0 (by the machine)");
			}
			int per = PER_SECOND.get();
			if (CONFIG_VERSION.get() < 2 && (per == 60 || per == 100)) {
				PER_SECOND.set(200);
				done.append(" tilesPerSecond ").append(per).append(" -> 200");
			}
			// (3, 11-25: meshFinalDensity's default became true; a file from before has the old default false written in it)
			if (CONFIG_VERSION.get() < 3 && !MESH_FINAL_DENSITY.get()) {
				MESH_FINAL_DENSITY.set(true);
				done.append(" meshFinalDensity false -> true (the heights from the generator's final density)");
			}
			// (4, 0.1.6.9, user 11-25: the far clouds on by default; a file from before has the old default false written in it)
			if (CONFIG_VERSION.get() < 4 && !MESH_CLOUDS.get()) {
				MESH_CLOUDS.set(true);
				done.append(" meshClouds false -> true (the far cloud layer)");
			}
			// (5, 0.1.6.9, user 11-25: true heights and adaptive cells on by default; a file from before may have false written in it)
			if (CONFIG_VERSION.get() < 5 && !MESH_TRUTH_HEIGHTS.get()) {
				MESH_TRUTH_HEIGHTS.set(true);
				done.append(" meshTruthHeights false -> true");
			}
			if (CONFIG_VERSION.get() < 5 && "off".equals(MESH_WITH_SHADERS.get())) {
				MESH_WITH_SHADERS.set("after");
				done.append(" meshWithShaders off -> after (the mesh drawn with a shader pack)");
			}
			if (CONFIG_VERSION.get() < 5 && !MESH_ADAPTIVE.get()) {
				MESH_ADAPTIVE.set(true);
				done.append(" meshAdaptive false -> true");
			}
			CONFIG_VERSION.set(CONFIG_NOW);
			SPEC.save();
			return done.toString();
		} catch (IllegalStateException e) {
			return "";
		}
	}

	public static int threads() {
		int n = of(THREADS, 0);
		return n > 0 ? n : Math.min(8, Math.max(2, Runtime.getRuntime().availableProcessors() / 4));
	}

	public static int range() {
		return of(RANGE, 6144);
	}

	public static int minSpeed() {
		return of(MIN_SPEED, 30);
	}

	public static int half() {
		return of(HALF, 6);
	}

	public static int ahead() {
		return of(AHEAD, 12);
	}
}

