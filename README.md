# bench/pack-jars

## 用途

容器里的整机测试：把整合包当前的 mods、编译依赖和相关配置放在一起，在容器里还原客户端和服务端环境。

**这个分支永远不合入 `main`、`integrate`、`release`。** 它是一个没有历史的孤立分支，只放测试素材，不放源码。

## 来源

- 模组：Early Warning（radaraddon）**0.1.6.8**。D:/5 下没有 0.1.6.8a 的 reobfJar 产物（`build/reobfJar/output.jar` 是 2026-10-17 的 1.5.5），所以没有放 0.1.6.8a。
- 整合包：`大冒险海权论V2.3 海猴V1.0`（Minecraft 1.20.1，Forge 47.3.32）当前的 mods 目录，取于 2026-11-25。

## 目录

| 目录 | 内容 |
|---|---|
| `jar/` | `early-warning-0.1.6.8.jar`，就是整合包 mods 目录里的那个 |
| `libs/` | D:/5/libs 整个目录（依赖 jar、反编译源码和解包文件） |
| `mods/` | 整合包当前的整个 mods 目录，共 136 个 jar，另有一个隐藏备份 `.bak-20261018-F9118378`（是 2026-10-18 的旧 radaraddon jar，没有 .jar 后缀，Forge 不会加载它） |
| `config/` | `radaraddon-dhground.toml`、`radaraddon-vsahead.toml`，以及 DistantHorizons、c2me、embeddium、lithostitched、oculus 的配置 |
| `datapacks/` | 整合包 kubejs 里两个改世界生成的数据文件（海底神殿结构间距、TAOV 岛屿结构标签），按原路径放在 `datapacks/kubejs/data/` 下。只改结构，不改地形噪声 |

## 刻意没放的东西

- 存档、playerdata、logs、crash-reports、启动器文件
- 带账号或令牌的配置：SimpleLogin、CustomSkinLoader 等
- `config/embeddium-fingerprint.json`：里面有从用户和路径算出的哈希值
- 整合包里没有 ctov 的配置文件，所以 config/ 里没有 ctov

## 校验

`SHA256SUMS.txt` 列出除它自己以外每个文件的 SHA256 和相对路径。文件按原样逐字节存入，没有做换行符转换。在仓库根目录运行：

```sh
sha256sum -c SHA256SUMS.txt
```
