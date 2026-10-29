# 巨炮开火与爆炸音效替换

- 状态：runtime-pending（本地实现完成，完整构建受环境阻塞）
- owner / 构建负责人：GPT 本会话；reviewer：未另行安排，不宣称独立审查通过。
- 基线：origin/main @ e16ed2e；工作分支 audio/naval-cannon-squad44。
- 用户要求：检查已有巨炮声音，使用本会话选出的 Squad 44 素材替换开火与爆炸。沿用本会话先本地制作的范围，不推送或部署。
- 文件范围：NavalCannonFireFx、NavalBurst、ModSounds、sounds.json、两种语言字幕及 OGG；WeaponSpectacle/WariumBlastFx 的音频开关；NukeSpectaclePacket/WariumBlastFxPacket 及对应客户端；RadarAddonNetwork 仅更新协议标识。伤害、弹道、物理和视觉参数不变。

## 方案与验收
- 原开火近远层共用同一视频音轨，超大音量并在近处重复通知播放；改为 120mm 主体配 105mm 回声，远距单独素材，单声道定位。
- NavalBurst 原来同时走通用演出音、Warium 爆音和弹道导弹音；新增巨炮专用爆音，巨炮终爆调用演出时关闭通用音频，但保持视觉、伤害和击退行为。
- 两类现有包增加 playAudio 布尔值；原构造器默认 true 保持其他武器行为；更新主通道协议，不增加包号。
- 四段 OGG 完整解码、mono/44100 Hz、留削波余量；给出制作脚本、来源和试听产物。
- 检查音效资源引用、包编解码 true/false 往返、原调用默认开启、巨炮关闭旧层、包注册顺序不变。
- 按仓库要求尝试 reobfJar --offline；本环境缺少 libs 本地依赖，必须明确构建及运行的实际结果。

## 实际验证与交付
- 四段 OGG 已生成：近开火 9.711s、远开火 6.007s、近爆炸 6.931s、远爆炸 6.389s；44100 Hz 单声道 Vorbis；解码峰值约 -2.97/-4.89/-3.11/-4.93 dBFS。
- 两段近处混合试听按实际代码音量渲染，峰值 -3.16/-1.61 dBFS；仅距离零、pitch=1 的离线参考，不能替代游戏实测。
- `tools/audio/verify_naval_audio.py`：真实两个包源码在 Java 17 API 替身下编译，12 组两包串联往返通过；覆盖 true/false、六种视觉 kind、默认开启音频、编码长度和读取边界。不是完整 Forge 编译。
- 四个 sounds.json 引用与两语言字幕、单声道格式检查通过；伤害/击退调用源码保留检查通过；`git diff --check` 通过。
- 主通道协议 353 → 353-naval-audio-1；注册顺序和数量未变，无新增包号。**基线本来已有 257 个顺序注册项，超过仓库指出的 8 位容量；本次未改该既有问题，后续整合前须单独核对。**
- 完整构建：最初 wrapper 的 Java 直连下载失败；补齐临时 JDK17 / Gradle8.1.1 后运行 `reobfJar --offline --no-daemon`，因缺少 ForgeGradle 缓存失败。还缺 build.gradle 引用的 15 个本地 jar；未生成 reobfJar，未执行 sealCores。
- 证据：art/naval_audio/verification.txt、art/naval_audio/build-blocked.txt、manifest.json；制作脚本 build_audio.py。素材根目录作为脚本参数，不硬编码用户机器路径。
- 范围：仅本地源码和资源，未推送、未合并、未部署。修改位置 /workspace/naval-audio，分支 audio/naval-cannon-squad44，基线 e16ed2e。
- 下一步：在完整项目构建环境执行 reobfJar/sealCores，核对既有通道容量，客户端和服务器同一构建全退再进；实测 0/100/500/1000/2000 格的开火与 HE/AP 终爆，导弹、航弹仍保留旧声。无需存档迁移或蓝图重新入库。
- 审查：本会话自查，未安排独立审查，不标注独立审查通过。

- 工作区规则检查：根 AGENTS 通过；基线交接文件已超 6 KiB，另有旧任务/经验超预算。本次保留他人条目，仅加短任务索引；未将该检查写成通过。

## 移植到整合线（Claude 主会话，10-29，用户要求随本次组包）
- 原分支 `audio/naval-cannon-squad44@619a91c6` 基于 10-25 旧 main，与整合线（巨炮 N/D 重置后）冲突 5 处，不直接合；改为在 `fix/naval-audio-port` 上按整合线代码移植，原分支保留不动。
- 原样采用：4 段 OGG、`art/naval_audio/*`、两个包的 `playAudio` 尾字段、`WeaponSpectacle`/`WariumBlastFx` 的音频开关重载、两客户端只关音不关画面、两语言字幕、`ModSounds` 两个爆音事件、`sounds.json`（远开火改指向独立文件，音量 1.0）。
- 适配整合线：`NavalBurst` 在整合线已删，爆音改接 `NavalWarhead.detonate`：HE / 舱内爆（`loud`）关通用演出音并播近 1.0 + 远 0.75 两层专用爆音，替掉原 `OrdinanceFlightAudio.playDetonate`；碎裂小爆照旧。开火声在整合线由 `NavalGunFxClient`（ext 通道）播，服务端 `NavalCannonFireFx` 已不放声，无需改；层音调 0.90/0.70/0.50 → 1.0/0.88/0.86（远层已是独立远距素材，不再降半调）。
- 主通道协议 372 → **373**（两包加尾字段，包数仍 251，注册顺序不变）；`test_emals_assets`/`test_rotor_sync`/`test_rcws_world_aim` 的协议钉改 373；顺带修 SH-3 后 ext=7 导致 `test_naval_gun_reset`/`test_rcws_world_aim` 钉 6 的既有失败。
- `tools/audio/verify_naval_audio.py` 基线改为整合线 `d596b1e4`、协议 373、伤害保留检查改查 `NavalWarhead`。
- 验证：verify_naval_audio PASS（含 12 组包往返）、test_naval_gun_reset / rcws_world_aim / rotor_sync / emals_assets / airborne_ant 通过。未做 Forge 全量编译与游戏试听：运行待验（0/100/500/1000/2000 格开火与 HE/AP 终爆；导弹、航弹仍旧声）。
