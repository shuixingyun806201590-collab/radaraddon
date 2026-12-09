# 运行时安装、存档与原世界缓存身份

针对生产 `ContinentWorldOverlay` 与 `TerrainBaseFingerprint` 的真实 Minecraft 1.20.1 API 专项，不重复区域形态测试。

```bash
python tools/ai/islands_runtime_review/run_runtime.py \
  --runtime /workspace/scratch/9486b68cb995/continent-real-runtime
```

结果：

```text
HOOK_FIXTURE cleared_only_class_ACC_FINAL=true methods_fields_codec_unchanged=true
TERRAIN_FINGERPRINT stable_restart=true settings=true density_same_key=true noise_same_key=true effective_resource=true unsupported_codec=0
RUNTIME_HOOK actual_codec_original_holder=true shared_holder_isolation=true clear=true fixture_only=true
RUNTIME_REVIEW PASS checks=38
```

## 实际覆盖

- 调用真实生产 install / originalSettings / clear；第二次 install 拒绝，clear 可重复调用。
- runtime getter 返回新的 direct holder，原 holder 身份被保留。另一个持有同一原 holder 的 generator 不受影响。
- 所有非 router 字段保持原值或原对象：噪声高度/单元尺寸、默认方块/液体、surface rule、spawn target、海平面、mob/aquifer/ore/random 开关；原 biome source 不变。另用反转过的 mob/aquifer/ore 开关确认它们未被大陆模板复写。
- 调用真实 `ChunkGenerator.CODEC.encodeStart`：启用期间的编码与未启用前完全一致，仍保存 `minecraft:overworld`，不出现私有 recipe 或运行时节点；再由真实 codec decode 恢复原 noise-settings key。
- 不兼容的海平面及 Nether 高度/液体 settings 被 compatibleBase 拒绝。
- 指纹在重新创建真实 vanilla registries 和实际资源管理器后保持稳定；原 settings 值、相同 key 下的 density/noise 注册表 payload、有效 worldgen 文件变化均使指纹变化。
- 同一资源由 upper pack 覆盖时，仅修改 lower pack 的被遮蔽文件不会改变指纹。
- 原 settings 或 density registry 中遇到刻意不可编码的第三方函数时，实际 helper 返回 `0` 并记录禁用预测磁盘缓存的 WARN，没有伪造稳定身份。

## 测具边界

本测试使用真正的 `RegistryOps`、`MappedRegistry`、`PathPackResources`、`MultiPackResourceManager` 与 Minecraft generator codec。`RegistryView` 只把原始 vanilla lookup 的 holder owner 提供给编码器，并用原生冻结 `MappedRegistry` 的独立副本提供 payload 遍历及同 key 变更；没有替换 Minecraft 序列化或指纹实现。

官方 `NoiseBasedChunkGenerator` 是 final，初次直接继承的测具在 javac 阶段被拒绝。因此 runner 在临时 classpath 内仅清除该类的 `ACC_FINAL` 标志，并断言该两字节之外与官方 class 完全一致；随后只用 subclass 的 getter 与公开 setter 模拟 Mixin 接口。原来的 private settings 字段、构造器、全部方法和 CODEC 字节码均保留。生产 jar/source 没有被此操作修改。

此结果验证真实保存入口与生产安装辅助类的行为；不等价于 Forge ModLauncher/Sponge 真正完成注入，也不代表用户 Windows 整合包、实际群岛数据或客户端已运行。该注入边界与先前 MCP/SRG 映射核查分别记录，不能合并成实机声明。
