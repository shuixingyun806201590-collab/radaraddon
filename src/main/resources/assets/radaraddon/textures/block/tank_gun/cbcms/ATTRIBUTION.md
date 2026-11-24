# Textures from CBC: Modern Warfare

The PNG files in this folder are unmodified copies from **CBC: Modern Warfare** 0.0.6c (Minecraft 1.20.1 Forge,
mod id `cbcmodernwarfare`, Modrinth project `cbcmodernwarfare`), by its authors. Licence as the mod's `mods.toml` states:
"MIT and CC BY-NC-SA (see github for details)"; assets are CC BY-NC-SA: credit the authors, non-commercial use only,
share-alike for anything made from them.

| File here | Original path in the mod jar |
|---|---|
| `steel_medium_barrel.png` | `assets/cbcmodernwarfare/textures/block/mediumcannon/steel_medium_barrel.png` |
| `steel_medium_recoil_barrel.png` | `assets/cbcmodernwarfare/textures/block/mediumcannon/steel_medium_recoil_barrel.png` |
| `steel_medium_breech.png` | `assets/cbcmodernwarfare/textures/block/mediumcannon/steel_medium_breech.png` |
| `sabot_steel.png` | `assets/cbcmodernwarfare/textures/block/projectile/sabot_steel.png` |
| `cartridge.png` | `assets/cbcmodernwarfare/textures/item/cartridge.png` |

Used by the TKG-1 tank gun models on the user's instructions of 2026-11-24 ("你还是直接使用cbc和cbcms的材质吧",
"直接从cbc和cbcms的模型基础上搞吧"). The models are CBC: Modern Warfare's too (mediumcannon barrel / recoil barrel /
flanged barrel, cartridge_sabot), copied with the texture rebound by `tools/ai/gen_tank_gun_art.py`. Create Big Cannons' own textures are not copied: the models name them in place
(`createbigcannons:block/...`), CBC being a hard dependency; the breech is our own model on CBC: Modern Warfare's `steel_medium_breech` texture.
