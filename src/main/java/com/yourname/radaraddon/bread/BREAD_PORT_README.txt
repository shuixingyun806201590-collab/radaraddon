Verbatim bread munitions + aviation racks port.
Hook from RadarAddonMod:
  MianbaosModernwarfareModSounds.REGISTRY.register(bus);
  MianbaosModernwarfareModBlocks.REGISTRY.register(bus);
  MianbaosModernwarfareModBlockEntities.REGISTRY.register(bus);
  MianbaosModernwarfareModItems.REGISTRY.register(bus);
  MianbaosModernwarfareModEntities.REGISTRY.register(bus);
  MianbaosModernwarfareModParticleTypes.REGISTRY.register(bus);
  MianbaosModernwarfareModMobEffects.REGISTRY.register(bus);
  MianbaosModernwarfareModMenus.REGISTRY.register(bus);
  MianbaosModernwarfareModVariables.init(bus) if present;
Client: MianbaosModernwarfareModEntityRenderers + ModModels + ModScreens + particle providers.
Merge bread_sounds_import.json into sounds.json manually/script.

Racks ported (aviation hangars):
  rack, bombrack, cluster/medium/fire/earthpenetrator/highresistance/nuclear bombracks,
  jdam_1/2rack, laser_guided_missile_rack, medium_missile_rack, close/far missile racks,
  agm_1/2rack, ag_mmissilemixed_rack, cruise/nuclear cruise racks, mixedrack + laser variants,
  rackcontrolterminal, movementtracker, terminalconector/terminalsaver.
NOT ported yet: ground launchers / VLS / AA / AT launchers / smoke launchers.
Port script: D:\5\_ia_tmp\port_bread_racks.py (incremental; never wipe bread package).
