# radaraddon 构建与发布（按需读）

源码 `D:/5`；工具只依赖本机 Python 标准库。版本信息动态查源码/产物，不在 AGENTS 重复维护。

## 路径与依赖
- `build.gradle` 是编译依赖来源；`libs/` 存本地 jar（多项 compileOnly），不要把整库复制到游戏 mods。
- CTAB-1 起 `libs/` 需要 `jei-1.20.1-forge-15.3.0.4.jar`（整合包同版本，SHA256 `908a41f6…18829d17`，compileOnly，不打包）。
- `src/main/java/com/yourname/radaraddon/` 是主源码；`src/main/resources/` 是随包资源；bread 是仍在使用的遗留实现。
- 2026-10-12 记录：编译 Java 17、Forge 47.2.0、VS 2.3 beta.10、Create 0.5.1.j、CBC 5.8.3edited、TAOV 0.7.2、ControlCraft 2.24.13、CBCMS 0.2.23。
- 同日海猴实际日志/文件：Java 21.0.7、Forge 47.3.32、TAOV 文件名 0.7.21、ControlCraft 2.25.6、CBCMS 0.3.7；这是待管理的基线差异，不代表已证明不兼容。不得无测试一次性升级/降级依赖。
- 日常 `python tools/ai/workspace.py context`；发布前 `context --hash` 核对构建和各目标。摘要计数仅提示，复杂注册需读实际代码。

## 编译
在 `D:/5` 的 PowerShell：
```powershell
$env:GRADLE_USER_HOME = 'C:\Users\3k9s\.gradle'
$env:JAVA_TOOL_OPTIONS = '-Xmx1024m'
.\gradlew.bat reobfJar --offline
```
需要快速定位编译错误时可先 `compileJava --offline`；发布仍必须完整 reobfJar。仅文档/Python 工具修改不跑 Gradle。
必须确认 `sealCores` 成功；产物 `build/libs/early-warning-1.0.0.jar`。仅 `jar`/Mojmap 产物不能交付生产。
发行包应有 `assets/radaraddon/seal/f.dat`、`r.dat`、`p.dat`，且三个 Work.class 不在包里。不要打印密钥。

## 部署与验证
- 既定目标在 `C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/` 下：`大冒险海权论V2.3 海猴V1.0`、`TAOV2 Sea Power`、`2.3c` 的 `mods/early-warning-1.0.0.jar`。拷贝完成后执行 `python tools/ai/workspace.py deploy-log --commit <git SHA> --note "说明"`。`--commit` 必填，工具核对 jar 内提交，不再接受推断。
- 代码交付沿用原部署授权，用户指定暂不部署时遵守。覆盖前核对交接、源码更新、已验证构建与运行状态；保留可追溯旧产物。
- 避免游戏运行中替换 jar 后继续测试，旧进程仍可能使用旧类；不自动强杀游戏/服务器。运行中则把部署标为待安全退出，并明确下一步。
- 专用服位置未确定或无法访问时不能声称已同步。记录实际覆盖目标、hash、协议与未完成目标。
- 只清理确认属于本模组的旧版本重复 jar（1.5.0/1.3.0/1.2.0/1.1.0/1.0.0），不通配删除其他 jar。
- 主通道及独立通道版本从各自源码读取；改变字段/注册次序/双端语义需更新对应版本，双端同 jar 完全退出再开。
- 蓝图/预览存量数据有变化才判断重新入库要求，不能每次一概要求或一概说不需要。
- 协议冲突不能只取较大数字：先对齐全部编码/解码和注册次序，再统一版本。
- 至少验证原 bug 场景；涉及网络/存档/物理的变更加客户端+专用服对应回归。构建通过不等于运行已验证。
- 更新任务卡完整结果；短交接只放当前基线与链接。长期结论存入经验索引。

## 历史来源
2026-07-30 jar 反编译还原历史和 VS2.4 备份信息保存在 [原环境文档](docs/ai/archive/2026-10-12-workflow/AGENTS_DEV_ENV.md)。仅追溯时读取，不能用旧协议数字指导当前部署。
