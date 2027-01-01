package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.vs2.facade.VsVersion;
import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * 条件 Mixin：TAOV / ControlCraft 仅在对应类存在时启用。
 * VS 2.4：跳过已删除的 GameTickForceApplier / 易碎 Krunch 内部注入。
 * 注意：Manifest MixinConfigs 会在 ModList 就绪前 prepare，禁止调用 ModList.get()。
 */
public class RadarMixinPlugin implements IMixinConfigPlugin {

    @Override
    public void onLoad(String mixinPackage) {
        System.out.println("[RadarAddon] Mixin plugin onLoad package=" + mixinPackage
                + " vs24=" + VsVersion.isVs24OrNewer());
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".MixinGearworkWheelChunkGuard")) {
            return !Boolean.getBoolean("radaraddon.disableGearworkChunkGuard")
                    && resourcePresent("com/verr1/gearwork/content/wheel/GearworkWheelBlockEntityBase.class");
        }
        if (mixinClassName.endsWith(".MixinDriveByWireSeat") || mixinClassName.endsWith(".MixinDriveByWireConnect")) {
            LoadingModList mods = LoadingModList.get();
            return mods != null && mods.getModFileById("drivebywire") != null;
        }
        if (mixinClassName.endsWith(".MixinDynamicVertexUpload")) {
            // ImmediatelyFast owns a required Redirect. Do not load its plugin or VertexBuffer during prepare.
            if (!resourcePresent("immediatelyfast-common.mixins.json")
                    && !resourcePresent("net/raphimc/immediatelyfast/injection/mixins/fast_buffer_upload/MixinVertexBuffer.class")) return true;
            try {
                return uploadAvailable(net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get().resolve("immediatelyfast.json"));
            } catch (RuntimeException | LinkageError unavailable) {
                return false;
            }
        }
        if (mixinClassName.endsWith(".MixinProjectileChunkQueue"))
            return matchesResource("rbasamoyai/ritchiesprojectilelib/chunkloading/ChunkManager.class",
                    "2ccdd95517d1831f7f412b67da08abb0927e7db493df91bb67c738a1a6440b33");
        if (mixinClassName.endsWith(".MixinTaovReadyWorld"))
            return matchesResource("com/verr1/taov/foundation/ai/context/IWorld$4.class",
                    "cb5a25875c8b6dfcccca04b7cf8ce190bd5dc849727f46d45a86228e86b56c6e");
        if (mixinClassName.endsWith(".MixinClockworkWandGate"))
            return matchesResource("org/valkyrienskies/clockwork/content/curiosities/tools/wanderwand/WanderWandItem$Companion.class",
                    "6fbb8af48d7a854e7b31435686781eb01c5968754c0486f1cf605ddb8f42bd3c");
        if (mixinClassName.endsWith(".MixinArchitecturyLogin"))
            return matchesResource("dev/architectury/networking/forge/NetworkManagerImpl.class",
                    "e099981c51e8659b6b039dae41d50eef180d132f7c6b9bfe9f0cdf81e3b408c4");
        if (mixinClassName.endsWith(".MixinEntityWetAirNoWait"))
            return matchesResource("com/possible_triangle/sliceanddice/mixins/EntityMixin.class",
                    "f7c6d1aab81d8ac4b14ce49c819faa9f01869e4febcd7c8afa9960aeeb9e71fe");
        if (mixinClassName.endsWith(".MixinVsIslandBudget"))
            return matchesResource("org/valkyrienskies/core/impl/shadow/Aq$d$a$1$a.class",
                    "dad458f8c63f3d2db2e92649beadbed19ee1525fd4ee0632db47f273743f8c5f")
                    && matchesResource("org/valkyrienskies/physics_api_krunch/KrunchPhysicsWorldSettings.class",
                    "06c843667012e76cfe5240bc3d0b5d937c18ca285e5c4d0c07c25193ad8fab73")
                    && shouldApplyMixin(targetClassName,"vs.MixinKrunchIslandTiming");
        if (mixinClassName.endsWith(".MixinNativeShipRayPhase") || mixinClassName.endsWith(".MixinVsInducerMeter"))
            return matchesResource("org/valkyrienskies/core/impl/shadow/Aq.class",
                    "15676a04b2efe8925374ef27c6f2627f9507cc4da09e0c88f2b2c1383a949f00");
        if (mixinClassName.endsWith(".MixinDhTerraceColour"))
            return matchesResource("loaderCommon/forge/com/seibel/distanthorizons/common/wrappers/world/ClientLevelWrapper.class",
                    "815d66ae23ef5f4c5aa56da07850e13f181fc74c4951e9b567b8399903bb0c9a");
        if (mixinClassName.endsWith(".MixinDhLightScan"))
            return !Boolean.getBoolean("radaraddon.disableDhLightScan")
                    && matchesResource("loaderCommon/forge/com/seibel/distanthorizons/common/wrappers/chunk/ChunkWrapper.class",
                    "c2f5466b194baa6d7800229335ed7f51024a7d12fa1fc9b3d1c1c8f64078c3cc");
        if (mixinClassName.endsWith(".MixinDhBridgeGlass"))
            return resourcePresent("com/llamalad7/mixinextras/injector/ModifyExpressionValue.class")
                    && resourcePresent("com/llamalad7/mixinextras/sugar/Local.class")
                    && matchesResource("com/seibel/distanthorizons/core/dataObjects/render/bufferBuilding/ColumnBox.class",
                    "d3a6ded68f92d2a7a393ebf2b7e0f282e63b7bf6be81512f7af9a3cce7da65cf")
                    && matchesResource("com/seibel/distanthorizons/core/util/RenderDataPointUtil.class",
                    "014b03ed56631f577b94703a05346d7e2b0f243305b3805dfa5864fd35227302");
        if (mixinClassName.endsWith(".MixinDhAirColumns") || mixinClassName.endsWith(".MixinDhAirOrder")) {
            String core = "com/seibel/distanthorizons/core/";
            return !Boolean.getBoolean("radaraddon.disableDhColumns")
                    && matchesResource(core + "render/LodRenderSection.class", "77aeb037a6f7d4a911a2ef2cdfa62995ba374e2a658b13fd26008d84764a85f3")
                    && matchesResource(core + "render/LodQuadTree.class", "862faaf5ff4dfa5b8d1742270c31e835df795664fcc4c3b577b80e8dc3e3e1d5")
                    && matchesResource(core + "dataObjects/render/ColumnRenderSource.class", "6d9c9276978dfd4809c21e9a17da63f09131ebc802cce715e76618825957aced")
                    && matchesResource(core + "util/RenderDataPointUtil.class", "014b03ed56631f577b94703a05346d7e2b0f243305b3805dfa5864fd35227302");
        }
        if (mixinClassName.endsWith(".MixinTrackTickBudget"))
            return !Boolean.getBoolean("radaraddon.disableRailTickBudget")
                && matchesResource("com/simibubi/create/content/trains/track/TrackBlock.class",
                    "b27e2b3e1cfd8064e781a9c4c3580b14fbb85dd6e634571d40b7697fed823df8");
        if (mixinClassName.endsWith(".MixinDhUploadPressure"))
            return !Boolean.getBoolean("radaraddon.disableDhUploadPacing")
                    && resourcePresent("com/llamalad7/mixinextras/injector/ModifyExpressionValue.class")
                    && matchesResource("com/seibel/distanthorizons/core/render/LodQuadTree.class",
                    "862faaf5ff4dfa5b8d1742270c31e835df795664fcc4c3b577b80e8dc3e3e1d5")
                    && matchesResource("com/seibel/distanthorizons/core/render/LodRenderSection.class",
                    "77aeb037a6f7d4a911a2ef2cdfa62995ba374e2a658b13fd26008d84764a85f3");
        if (mixinClassName.endsWith(".MixinDhGenerationPressure"))
            return !Boolean.getBoolean("radaraddon.disableDhGenerationPacing")
                && matchesResource("com/seibel/distanthorizons/core/generation/WorldGenerationQueue.class",
                    "aab7b3cc6b3aafd902d0d2b9e848abed4474a184e2abc0695576cf21be1ead67");
        if (mixinClassName.endsWith(".MixinLoadedToolRay"))
            return !Boolean.getBoolean("radaraddon.disableLoadedToolRay")
                && matchesResource("net/spaceeye/vmod/utils/RaycastFunctions.class",
                    "16e2386d1ab56fd82adef7423e906b1aff2966747d3129a470ce4c61901d6f32");
        if (mixinClassName.endsWith(".MixinPlacementEntities"))
            return !Boolean.getBoolean("radaraddon.disablePlacementEntities")
                && matchesResource("net/spaceeye/vmod/schematic/SchematicActionsQueue$SchemPlacementItem.class",
                    "5e32aea33eddc0f3bcfa6f6167070b4fa71e6fa19670b08d3a91e0cac1161792");
        if (mixinClassName.endsWith(".MixinPlacementQueue") || mixinClassName.endsWith(".MixinPlacementBounds"))
            return !Boolean.getBoolean("radaraddon.disablePlacementBounds")
                && matchesResource("net/spaceeye/vmod/schematic/VModShipSchematicV2Kt.class",
                    "25143e31f513a36847857bce93cf87e5bf229db59843bb296f6e6bdf91b1f834")
                && matchesResource("net/spaceeye/vmod/schematic/SchematicActionsQueue.class",
                    "43cb9199aa3a88235ecdd6333ab15e335a96a62b894fd759f891ec7f68d5b088")
                && matchesResource("net/spaceeye/vmod/schematic/SchematicActionsQueue$SchemPlacementItem.class",
                    "5e32aea33eddc0f3bcfa6f6167070b4fa71e6fa19670b08d3a91e0cac1161792");
        if (mixinClassName.endsWith(".MixinPreviewDirty"))
            return !Boolean.getBoolean("radaraddon.disablePreviewDirty")
                && matchesResource("net/spaceeye/vmod/rendering/types/special/FakeLevel.class",
                    "67da28b9f59769a4b604ba7c4f8a0b94ed51af8c071ad64f4bf9744a8c61f61a");
        if (mixinClassName.endsWith(".MixinPreviewRedraw"))
            return !Boolean.getBoolean("radaraddon.disablePreviewCopycat")
                && matchesResource("net/spaceeye/vmod/rendering/types/special/FakeLevel.class",
                    "67da28b9f59769a4b604ba7c4f8a0b94ed51af8c071ad64f4bf9744a8c61f61a")
                && matchesResource("com/copycatsplus/copycats/utility/BlockEntityUtils.class",
                    "8879bc23a56e6d78448018380f97ff64e84d62296d599b3855530cf7d3c522dc");
        if (mixinClassName.endsWith(".MixinPreviewCopycat"))
            return !Boolean.getBoolean("radaraddon.disablePreviewCopycat")
                && matchesResource("net/spaceeye/vmod/rendering/types/special/FakeLevel.class",
                    "67da28b9f59769a4b604ba7c4f8a0b94ed51af8c071ad64f4bf9744a8c61f61a")
                && matchesResource("com/copycatsplus/copycats/foundation/copycat/CCCopycatBlockEntity.class",
                    "6eafc88f3b718cef73e672ab931eec9eefd36afacc8177673e572c9267118f46");
        if (mixinClassName.endsWith(".MixinTraceSparkStop"))
            return matchesResource("me/lucko/spark/common/command/modules/SamplerModule.class",
                    "eb9c47b3c57e36e322b49df7225cd0b9e9b48513827b3263d3fe5945ae783497");
        if (mixinClassName.endsWith(".MixinWorldRenderWindow"))
            return !Boolean.getBoolean("radaraddon.disableRenderWindow")
                && matchesResource("org/valkyrienskies/mod/mixin/client/renderer/MixinGameRenderer.class",
                    "87d5f3d490993ea56ea8670459970d82fe7a4f38da6f7b8a91316b37918d30dc");
        if (mixinClassName.endsWith(".MixinDhRootIterator"))
            return !Boolean.getBoolean("radaraddon.disableDhRootWindow")
                && matchesResource("com/seibel/distanthorizons/core/util/objects/quadTree/QuadTree.class",
                    "f8230bca927f142c0b10124b2be256ee00604ba5a7bbf77eb5db76c010a80e5d")
                && matchesResource("com/seibel/distanthorizons/core/util/objects/quadTree/QuadTree$QuadTreeNodeIterator.class",
                    "9b85cd0243588632c601e3d669d76a23d99255fc6d68219057b6b234f15b8b30");
        if (mixinClassName.endsWith(".MixinDhLazyGlTask"))
            return !Boolean.getBoolean("radaraddon.disableDhLazyGlTask")
                && matchesResource("com/seibel/distanthorizons/core/render/glObject/GLProxy.class",
                    "6f31ff6b88cfca62d7e0a5a07e40b3f3eee7d9ecfd545452431fa15feb16fc9d");
        if (mixinClassName.endsWith(".MixinDhFreshStorage"))
            return !Boolean.getBoolean("radaraddon.disableDhFreshStorage")
                && matchesResource("com/seibel/distanthorizons/core/render/glObject/buffer/GLBuffer.class",
                    "5f8cb6c00b4b561b2a1837991c09e3ee3ff59ff4e13bbf2c3702b34f61a3bd41")
                && matchesResource("com/seibel/distanthorizons/core/render/glObject/buffer/GLVertexBuffer.class",
                    "fdb4c0d39184607596d4ed28d95be294ed0c7ecf9db91a7a88a9b5f91f037a80");
        if (mixinClassName.endsWith(".MixinDhEmptyEventDispatch"))
            return matchesResource("com/seibel/distanthorizons/coreapi/DependencyInjection/ApiEventInjector.class",
                    "43e64ee864686562c389bdc77624b83715bb0dd8a002734492b8d8a402cd12f7")
                && matchesResource("com/seibel/distanthorizons/coreapi/DependencyInjection/DependencyInjector.class",
                    "4416e6ce5bb6c954d9cf856908d4dffffb7a997307c7f741fb282877c612064b");
        if (mixinClassName.endsWith(".MixinImpactShipWatch"))
            return !VsVersion.isVs24OrNewer() && resourcePresent("org/valkyrienskies/mod/common/util/MinecraftPlayer.class");
        if (mixinClassName.endsWith(".MixinCraftAeroBatch") || mixinClassName.endsWith(".MixinCraftAeroForce"))
            return matchesResource("com/verr1/controlcraft/content/valkyrienskies/attachments/FlapForceInducer.class", "318dbb869c61aac77257810f8df100a710283501c4518e2d365d298439875516") && matchesResource("com/verr1/controlcraft/content/valkyrienskies/controls/InducerControls.class", "0adad63d2809c41fcde49ae4d227cdb713f3bc93b371c82a708732840b791e74");
        if (mixinClassName.endsWith(".MixinDensityAddScratch"))
            return Boolean.getBoolean("radar.perf.ap2Reuse");
        if (mixinClassName.endsWith(".MixinFlightField"))
            return matchesResource("com/verr1/controlcraft/foundation/data/SynchronizedField.class", "39c51286a0faedcf709a5f4b6d7b7eb5fd6a5a66917dce260a2ddde06fab402a");
        if (mixinClassName.endsWith(".MixinCraftLuaInput") || mixinClassName.endsWith(".MixinCraftLuaBus"))
            return matchesResource("com/verr1/controlcraft/content/links/integration/LuaBlockEntity.class", "b69fb24df17b1d5580b6f38dfdefdd406f41c8acf5cecfa4050dcfe5f09c50cc") &&
                    matchesResource("com/verr1/controlcraft/foundation/cimulink/core/components/luacuit/Luacuit.class", "7654e318f474f8f8f90721f759cc7d02f41e92009f0a15ecf7acafa59dc75a13");
        boolean dhHeight = mixinClassName.endsWith(".MixinWorldGenRegionHeightRead")
                || mixinClassName.endsWith(".MixinDhRegionReadQueries");
        if (dhHeight && !resourcePresent("com/llamalad7/mixinextras/injector/wrapoperation/WrapOperation.class")) return false;
        if (mixinClassName.endsWith(".MixinDhRegionWriteCheck") || dhHeight) {
            // The private region lookup, locks and read-only caller were inspected on this Forge build.
            String resource = "loaderCommon/forge/com/seibel/distanthorizons/common/wrappers/worldGeneration/mimicObject/DhLitWorldGenRegion.class";
            return matchesResource(resource, "1f3519edfb9fb334980694b52f653732a6d459f5dbca9acd1915283f0d7454d8");
        }
        if (mixinClassName.endsWith(".MixinXaeroFlightSave"))
            return !Boolean.getBoolean("radaraddon.disableXaeroFlightSave")
                    && matchesResource("xaero/map/file/worldsave/WorldDataReader.class",
                    "b822968ad414cd24439c356538279bdb3ac3479e9c0131b454a20bd7ecbfa520");
        if (mixinClassName.endsWith(".MixinXaeroUploadBenchmark")
                || mixinClassName.endsWith(".MixinXaeroTextureUploader")) {
            // Both halves require the inspected WorldMap 1.38.8 bytecode; unknown versions keep their own timing.
            return !Boolean.getBoolean("radar.perf.disableAsyncMapUpload")
                    && matchesResource("xaero/map/graphics/TextureUploader.class",
                    "da65a87cf2881ece8147bd12caaf6e92b08b60ba2f8a62f45421f1ca15df3b7a")
                    && matchesResource("xaero/map/graphics/TextureUploadBenchmark.class",
                    "c8079e1e10aa6c3ddbffc5d9b6059018121c599a7b33de4b30038c75fce43904");
        }
        if (mixinClassName.endsWith(".MixinLevelMetadataGzip"))
            return !Boolean.getBoolean("radaraddon.disableFastLevelMetadata");
        if (mixinClassName.endsWith(".MixinXaeroVram"))
            return !Boolean.getBoolean("radaraddon.disableMapVramCache")
                && matchesResource("xaero/map/MapLimiter.class",
                    "84f82b71bf48650d6d72d43bfd2a605718617e65223e7c929a05d55f9fe95977");
        if (mixinClassName.endsWith(".MixinXaeroFrame"))
            return !Boolean.getBoolean("radaraddon.disableMapFrameBudget")
                && matchesResource("xaero/map/MapProcessor.class",
                    "338d7d1a82f40dd8d1a51a40e6cc50bfe1b153f3b4fa2ba07a318483c590beee")
                && matchesResource("xaero/map/region/texture/RegionTexture.class",
                    "dcf16326026064f55a438e7d660f9f4477fc2cd0ed32c94e4b876320705b5238");
        if (mixinClassName.endsWith(".MixinXaeroEmptyMapPage")) {
            return resourcePresent("com/llamalad7/mixinextras/injector/ModifyExpressionValue.class")
                    && matchesResource(targetClassName.replace('.', '/') + ".class",
                    "212a84a3456e13b5afa547e831474d1ff197c4e10642085a84359eb4cdb47bef");
        }
        if (mixinClassName.endsWith(".MixinDhOptifinePresence")) {
            return matchesResource(targetClassName.replace('.', '/') + ".class",
                    "7c6597d331aaa7cabb8e51836a0228d9fef1b2db98526b6b41b514a63553a0bf");
        }
        if (mixinClassName.endsWith(".MixinDhTerrainOwnership")) {
            // Official 1.20.1 DH 3.2.0-b / 2.4.5-b draw exits inspected from their actual jars.
            String resource = targetClassName.replace('.', '/') + ".class";
            boolean compatible = matchesResource(resource, "b9e82f978336302f2b42fc5245435b35e022b8c4bffee1ae52799cf3333e1c67")
                    || matchesResource(resource, "576168fc326591e452685e5e27a91e915899a901885ce7ea1e914ba157c6d73e");
            if (!compatible && resourcePresent(resource)) System.err.println("[RadarAddon] Unsupported DH terrain pass; FarMesh waits for verified world ownership");
            return compatible;
        }
        if (mixinClassName.endsWith(".MixinDhOpaqueFootprint")) {
            // The legacy local-variable injection and packed vertex layout must not guess on an unknown build.
            String resource = targetClassName.replace('.', '/') + ".class";
            String builder = "com/seibel/distanthorizons/core/dataObjects/render/bufferBuilding/LodQuadBuilder.class";
            boolean compatible = (matchesResource(resource, "6cfacd363fdf04cbf6b2bfd44024ad119fc8d4468163cd739ae3f095db858687")
                    && matchesResource(builder, "6c5da4439cc6e52e4acc9ea7af45800ba8a2aa41711936e40599f53548fe3529"))
                    || (matchesResource(resource, "88a69ca06f800cc2989b4c03edf666b25a649f283c39e9f9b3d72243c64ce8ae")
                    && matchesResource(builder, "e39ca737527147547f409010f4f5dd8841fcaa03dafbd3d4e2563b39a3b164c9"));
            if (!compatible && resourcePresent(resource)) System.err.println("[RadarAddon] Unsupported DH opaque buffer layout; FarMesh waits for verified world ownership");
            return compatible;
        }
        if (mixinClassName.endsWith(".MixinCanaryRiderWorldHeight")) {
            return resourcePresent("com/abdelaziz/canary/mixin/world/inline_block_access/LevelMixin.class");
        }
        if (mixinClassName.endsWith(".MixinFarMeshPackHdr")) {
            return Boolean.parseBoolean(System.getProperty("radar.farmesh.hdrLinearColortex0","true"))
                    && !Boolean.getBoolean("radar.farmesh.opt.noPackSkyGrade")
                    && resourceHasUtf8("net/irisshaders/iris/pipeline/IrisRenderingPipeline.class", "finalizeLevelRendering");
        }
        if (mixinClassName.contains(".taov.")) {
            if (mixinClassName.contains("MixinTaovHelmPendulumWeather")) {
                // 0.7.21 才有舵机横摇；只查 class 字节，勿 Class.forName 目标
                return resourceHasUtf8(
                        "com/verr1/taov/blocks/player_helm/PlayerHelmBlockEntity.class",
                        "setRollAmplitude");
            }
            if (mixinClassName.contains("MixinExperimentalBigCannonGasAim")
                    || mixinClassName.contains("MixinTaovExpCannonWeather")) {
                // 勿 Class.forName：会把 cannon_control 父类提前 load → MixinTargetAlreadyLoadedException
                return resourcePresent("com/verr1/taov/experimental_naval/weapon/big_cannon/ExperimentalBigCannonControllerBlockEntity.class");
            }
            // 勿用 ModList：early prepare 阶段为 null，会直接 FATAL
            // 勿 Class.forName(AIBigCannon…)：会加载超类 CannonControllerBlockEntity，随后 ScopeHold FATAL
            return resourcePresent("com/verr1/taov/TaovMod.class")
                    || resourcePresent("com/verr1/taov/blocks/cannon_control/big_cannon/AIBigCannonControllerBlockEntity.class");
        }
        if (mixinClassName.contains("MixinCameraClientChunkCacheExtension")) {
            return resourcePresent(
                    "com/verr1/controlcraft/foundation/camera/CameraClientChunkCacheExtension.class");
        }
        if (mixinClassName.contains("MixinCameraClipLoadedChunks")) {
            return resourcePresent("com/verr1/controlcraft/content/blocks/camera/CameraBlockEntity.class")
                    && resourcePresent("org/valkyrienskies/mod/common/world/RaycastUtilsKt.class");
        }
        if (mixinClassName.contains("MixinComputerServerLuaRadar25")) {
            return resourcePresent(
                    "com/verr1/controlcraft/content/links/computer/lua/libs/ServerPlantLib.class");
        }
        if (mixinClassName.contains("MixinComputerServerLuaRadar")) {
            return resourcePresent(
                    "com/verr1/controlcraft/content/links/computer/ComputerServerLua.class");
        }
        if (mixinClassName.contains("MixinCcPlantGetter")) {
            return resourcePresent("com/verr1/controlcraft/foundation/cimulink/game/PlantGetter.class");
        }
        if (mixinClassName.contains("MixinCcFieldSyncTracking")
                || mixinClassName.contains("MixinCcNetworkHandlerTracking")
                || mixinClassName.contains("MixinCcBlockSyncTracking")) {
            // Written against ControlCraft 2.25.6 bytecode; the shadows need `SmartBlockEntity delegate`.
            String sync = "com/verr1/controlcraft/foundation/network/sync/ClientboundFieldSyncHandler.class";
            String smart = "Lcom/simibubi/create/foundation/blockEntity/SmartBlockEntity;";
            if (!resourceHasUtf8(sync, "flushQueued")) return false;
            if (mixinClassName.contains("MixinCcFieldSyncTracking")) {
                return resourceHasUtf8(sync, "delegate") && resourceHasUtf8(sync, smart);
            }
            if (mixinClassName.contains("MixinCcNetworkHandlerTracking")) {
                String nh = "com/verr1/controlcraft/foundation/network/handler/NetworkHandler.class";
                return resourceHasUtf8(nh, "syncForAllPlayers") && resourceHasUtf8(nh, "delegate")
                        && resourceHasUtf8(nh, smart);
            }
            return targetClassName != null && resourcePresent(targetClassName.replace('.', '/') + ".class");
        }
        if (mixinClassName.contains(".controlcraft.")) {
            return resourcePresent("com/verr1/controlcraft/foundation/vsapi/PhysShipWrapper.class");
        }
        if (mixinClassName.endsWith(".MixinVsTerrainFilter"))
            return !Boolean.getBoolean("radaraddon.disableTerrainVoxelFilter")
                    && matchesResource("org/valkyrienskies/mod/mixin/server/world/MixinServerLevel.class",
                    "204527a32798ddf58cd7f54499b72a1c958901755a0d7139e86a1885c5771009");
        if (mixinClassName.contains("MixinVsDenseVoxelUpdate")) {
            // Written against VS 2.3.0-beta.10 (dense builder + BlockStateInfo.Cache); 2.4 changed the terrain API.
            return !VsVersion.isVs24OrNewer()
                    && resourcePresent("org/valkyrienskies/mod/common/VSGameUtilsKt.class")
                    && resourcePresent("org/valkyrienskies/mod/common/BlockStateInfo$Cache.class");
        }
        if (mixinClassName.contains("MixinVsAdditionEntityDragger")) {
            return resourcePresent(
                    "io/github/xiewuzhiying/vs_addition/context/ExtendedEntityDragger.class");
        }
        if (mixinClassName.contains("MixinLivingEntityDismountChunkGuard")
                || mixinClassName.contains("MixinEntityShipCollisionUnloadedFreeze")
                || mixinClassName.contains("MixinServerChunkCacheShipYardGuard")
                || mixinClassName.contains("MixinServerPlayerShipYardUntrackGuard")
                || mixinClassName.contains("MixinClientChunkCacheShipYardGuard")
                || mixinClassName.contains("MixinVSGameUtilsKtLaserPodCamera")
                || mixinClassName.contains("MixinShipAssemblyKtIndustry")
                || mixinClassName.contains("MixinShipAssemblerItemIndustry")
                || mixinClassName.contains("MixinShipCreatorItemIndustry")
                || mixinClassName.contains("MixinQueryableShipDataRemoveSafe")
                || mixinClassName.contains("MixinShipObjectClientWorldRemoveSafe")
                || mixinClassName.contains("MixinTickableCoroutineSafe")) {
            if (mixinClassName.contains("MixinShipObjectClientWorldRemoveSafe")) {
                return resourcePresent("org/valkyrienskies/core/impl/game/ships/ShipObjectClientWorld.class");
            }
            if (mixinClassName.contains("MixinTickableCoroutineSafe")) {
                return resourcePresent(
                        "org/valkyrienskies/core/impl/util/coroutines/TickableCoroutineDispatcher$tick$1.class");
            }
            return resourcePresent("org/valkyrienskies/core/impl/game/ships/QueryableShipDataImpl.class")
                    || resourcePresent("org/valkyrienskies/mod/common/VSGameUtilsKt.class")
                    || resourcePresent("org/valkyrienskies/mod/common/ValkyrienSkiesMod.class")
                    || resourcePresent("org/valkyrienskies/mod/common/assembly/ShipAssemblyKt.class");
        }
        // VS 2.4：这些目标类已删除或内部重构，强注会 FATAL
        if (mixinClassName.contains("MixinGameTickForceApplier")) {
            return resourcePresent("org/valkyrienskies/mod/common/util/GameTickForceApplier.class");
        }
        // Exact 2.3 beta.10 ABI: all three probes or none. No native overloads or force cancellation.
        if (mixinClassName.endsWith(".MixinPhysShipApplyQueuedForces")
                || mixinClassName.endsWith(".MixinKrunchIslandTiming")
                || mixinClassName.endsWith(".MixinKrunchWorldPreStep")) {
            return matchesResource("org/valkyrienskies/core/impl/game/ships/PhysShipImpl.class",
                    "b6bd981576731ff1ebde17a16bfd5b6ab38a8291c4a2f89c73dbcfc7b6b81bb1")
                    && matchesResource("org/valkyrienskies/physics_api_krunch/KrunchNativePhysicsWorldIsland.class",
                    "ea1ffce62a60f914e6e953614018a2d72ed12eb7393113852281695fc10b4cde")
                    && matchesResource("org/valkyrienskies/physics_api_krunch/KrunchNativePhysicsWorldReference.class",
                    "36457ac0c48b05314ace7a3592389db2d0aefc4b1fa65b0ea4bb4a7fc9e3fd7c");
        }
        if (mixinClassName.contains("MixinKrunchQueuedSnapshot")
                || mixinClassName.contains("MixinKrunchVoxelChunkCloseSafe")
                || mixinClassName.contains("MixinVsPhysicsThreadBoost")
                || mixinClassName.contains("MixinVsPhysicsTickBoost")
                || mixinClassName.contains("MixinVsPhysicsThreadLambda")) {
            // VS 2.4：shadow.At 等变为 interface / 包结构变了，强注会 InvalidMixinException
            if (VsVersion.isVs24OrNewer()) {
                return false;
            }
            // 2.3：目标不存在则跳过（只查资源，勿 Class.forName 目标）
            if (targetClassName != null && !targetClassName.isEmpty()) {
                String path = targetClassName.replace('.', '/') + ".class";
                return resourcePresent(path);
            }
            return true;
        }
        if (mixinClassName.contains("MixinEmbeddiumShipRebuildOrder")) {
            // VSR-1：VS 2.4.0 起官方按距离排序（类里有 getSquaredDistance）；2.3 beta.10..12 只 addAll 到队尾才需要补丁
            String vsMixin = "org/valkyrienskies/mod/mixin/mod_compat/sodium/MixinRenderSectionManager.class";
            return resourcePresent("me/jellysquid/mods/sodium/client/render/chunk/RenderSectionManager.class")
                    && resourcePresent(vsMixin)
                    && !resourceHasUtf8(vsMixin, "getSquaredDistance");
        }
        if (mixinClassName.endsWith(".MixinEmbeddiumMeshBudget")) {
            String manager = "me/jellysquid/mods/sodium/client/render/chunk/RenderSectionManager.class";
            return resourcePresent(manager) && resourceHasUtf8(manager, "submitRebuildTasks")
                    && resourceHasUtf8(manager, "awaitCompletion") && resourceHasUtf8(manager, "createRebuildTask");
        }
        if (mixinClassName.endsWith(".MixinFalloutSlice")) {
            String world = "me/jellysquid/mods/sodium/client/world/";
            return resourcePresent(world+"WorldSlice.class")
                    && resourcePresent(world+"biome/BiomeColorCache.class")
                    && resourcePresent(world+"biome/BiomeColorSource.class")
                    && resourceHasUtf8(world+"WorldSlice.class","getColor");
        }
        if (mixinClassName.contains(".embeddium.")) {
            // 禁止 Class.forName(DefaultChunkRenderer)：会提前加载目标 → MixinTargetAlreadyLoadedException
            return resourcePresent("me/jellysquid/mods/sodium/client/SodiumClientMod.class")
                    || resourcePresent("me/jellysquid/mods/sodium/client/gui/SodiumGameOptions.class");
        }
        if (mixinClassName.contains(".cc.")) {
            return resourcePresent("dan200/computercraft/shared/turtle/core/TurtlePlaceCommand.class");
        }
        if (mixinClassName.contains(".polymorph.")) {
            return resourcePresent("com/illusivesoulworks/polymorph/common/CommonEventsListener.class")
                    || resourcePresent("com/illusivesoulworks/polymorph/common/impl/PolymorphCommon.class");
        }
        if (mixinClassName.contains(".pfm.")) {
            return resourcePresent("com/unlikepaladin/pfm/PaladinFurnitureMod.class");
        }
        if (mixinClassName.contains(".mapsyncer.")) {
            return resourcePresent("com/mapsyncer/MapSyncer.class");
        }
        if (mixinClassName.endsWith(".MixinFlwShipLightCoordinates")
                || mixinClassName.endsWith(".MixinFlywheelContraptionLightShader")) {
            return resourcePresent("org/valkyrienskies/mod/forge/mixin/compat/create/client/MixinFlwContraption.class")
                    && resourcePresent("com/simibubi/create/content/contraptions/render/FlwContraption.class")
                    && resourcePresent("com/jozufozu/flywheel/core/source/ShaderSources.class");
        }
        if (mixinClassName.contains(".create.")) {
            // 勿 Class.forName 目标类：会提前加载 → MixinTargetAlreadyLoadedException
            return resourcePresent("com/simibubi/create/content/kinetics/base/KineticBlockEntity.class");
        }
        if (mixinClassName.contains("MixinMountedDualCannonFire")) {
            return resourcePresent(
                    "com/cainiao1053/cbcmoreshells/cannon_control/contraption/MountedDualCannonContraption.class");
        }
        if (mixinClassName.contains("MixinCannonTorpedoNetPenetration")) {
            return resourcePresent(
                    "com/cainiao1053/cbcmoreshells/munitions/big_cannon/AbstractCannonTorpedoProjectile.class");
        }
        if (mixinClassName.contains(".cbc.")) {
            System.out.println("[RadarAddon] enabling CBC mixin: " + mixinClassName);
            return true;
        }
        return true;
    }

    /** 只查资源，不触发类加载（避免 Mixin 目标被提前 load）。 */
    private static boolean matchesResource(String path, String sha256) {
        try (var in = RadarMixinPlugin.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) return false;
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(in.readAllBytes());
            return java.util.HexFormat.of().formatHex(digest).equals(sha256);
        } catch (java.io.IOException | java.security.NoSuchAlgorithmException e) {
            return false;
        }
    }

    // IF defaults to enabled. Missing or unreadable config must not claim its call site.
    static boolean uploadAvailable(java.nio.file.Path config) {
        try (var reader = java.nio.file.Files.newBufferedReader(config)) {
            var value = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().get("fast_buffer_upload");
            return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                    && !value.getAsBoolean();
        } catch (java.io.IOException | RuntimeException unavailable) {
            return false;
        }
    }

    private static boolean resourcePresent(String path) {
        try {
            ClassLoader cl = RadarMixinPlugin.class.getClassLoader();
            return cl != null && cl.getResource(path) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /** class 文件里有该 UTF-8 常量才启用 mixin（方法/字段存在性，仍不 load 类）。 */
    private static boolean resourceHasUtf8(String path, String needle) {
        if (needle == null || needle.isEmpty()) return false;
        try {
            ClassLoader cl = RadarMixinPlugin.class.getClassLoader();
            if (cl == null) return false;
            try (java.io.InputStream in = cl.getResourceAsStream(path)) {
                if (in == null) return false;
                byte[] buf = in.readAllBytes();
                byte[] n = needle.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                return indexOf(buf, n) >= 0;
            }
        } catch (Throwable t) {
            return false;
        }
    }

    private static int indexOf(byte[] hay, byte[] needle) {
        outer:
        for (int i = 0; i <= hay.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (hay[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    private static long callCount(ClassNode node, String handler) {
        long count = 0;
        for (org.objectweb.asm.tree.MethodNode m : node.methods)
            for (org.objectweb.asm.tree.AbstractInsnNode i : m.instructions)
                if (i instanceof org.objectweb.asm.tree.MethodInsnNode call && call.name.contains(handler)) count++;
        return count;
    }

    private static void auditChunkFree(ClassNode node, String mixin) {
        if (mixin == null) return;
        if (mixin.endsWith(".MixinEntityChunkFree")) {
            if (callCount(node, "radaraddon$chunkFreeAlways") == 1) com.yourname.radaraddon.world.ChunkFreeHookAudit.mark(1);
            if (callCount(node, "radaraddon$chunkFreeSave") == 1) com.yourname.radaraddon.world.ChunkFreeHookAudit.mark(2);
        } else if (mixin.endsWith(".MixinServerLevelChunkFreeTick")) {
            if (callCount(node, "radaraddon$chunkFreeRange") == 1) com.yourname.radaraddon.world.ChunkFreeHookAudit.mark(4);
        } else if (mixin.endsWith(".MixinServerChunkCacheRiderNoWait")) {
            if (callCount(node, "radaraddon$riderNoWait") == 1) com.yourname.radaraddon.world.ChunkFreeHookAudit.mark(8);
        } else if (mixin.endsWith(".MixinServerLevelRiderScope")) {
            if (callCount(node, "radaraddon$riderEnter") == 2 && callCount(node, "radaraddon$riderLeave") >= 2)
                com.yourname.radaraddon.world.ChunkFreeHookAudit.mark(16);
        } else if (mixin.endsWith(".MixinTransientChunkFreeAudit")) {
            if (callCount(node, "isAlwaysTicking") + callCount(node, "m_142389_") >= 3)
                com.yourname.radaraddon.world.ChunkFreeHookAudit.mark(64);
        }
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (mixinClassName.endsWith(".MixinEntityWetAirNoWait")) {
            com.yourname.radaraddon.compat.WetAirReadTransform.apply(targetClass);
            System.out.println("[RadarAddon] Reviewed Slice & Dice wet-air read bridge matched=1");
        }
        if (mixinClassName.endsWith(".MixinDhEmptyEventDispatch")) {
            boolean applied = com.yourname.radaraddon.compat.DhEmptyEventPatch.apply(targetClass);
            System.out.println("[RadarAddon] DH empty-event dispatch matched=" + applied);
        }
        if (mixinClassName != null && mixinClassName.endsWith(".MixinCanaryRiderWorldHeight")) {
            boolean applied = com.yourname.radaraddon.compat.canary.CanaryHeightPatch.apply(targetClass);
            if (Boolean.getBoolean("hse.transitionDiagnostics"))
                System.out.println("[RiderWorldHeight] reviewed Canary reader matched=" + applied);
        }
        auditChunkFree(targetClass, mixinClassName);
        if (mixinClassName != null && mixinClassName.endsWith(".MixinFluidFaceKeys")) {
            boolean applied = com.yourname.radaraddon.compat.FluidFaceKeyPatch.apply(targetClass);
            if (Boolean.getBoolean("hse.transitionDiagnostics"))
                System.out.println("[FluidFaceKeys] reviewed private wall check matched=" + applied);
        }
        if (mixinClassName != null && mixinClassName.contains(".vs.")) {
            System.out.println("[RadarAddon] VS mixin OK: " + mixinClassName + " -> " + targetClassName);
        }
    }
}
