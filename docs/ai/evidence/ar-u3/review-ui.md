# AR-U3 UI 与独立远端验收

## 固定版本与结果

只读验收 [源码提交 7c69ae7a4094394df702652eaa27173c2bfb05aa](https://github.com/shuixingyun806201590-collab/radaraddon/commit/7c69ae7a4094394df702652eaa27173c2bfb05aa)，父提交 `14b1107c2d7bab465b9202f602215f97015b8dd8`，源码树 `7293fae66778cad529fa00e2f6d8914a56772390`。本审查不表示分支已经合并或 JAR 已经部署。

原始 compare API 返回 **122 条变更：67 修改、55 新增，ahead 1 / behind 0**。路径集合与 [source-manifest.json](source-manifest.json) 的 121 项加清单自身精确一致；无额外、缺失、删除或重命名。先用 compare 与固定 Git tree 将路径绑定到实际 blob、模式和大小，再逐个获取完整 blob 正文。连接器返回已解码 UTF-8 内容；本地按原字节重新计算 Git blob SHA-1、SHA-256 和字节数，**122/122 全部匹配清单**，首次核验也全部匹配冻结工作文件。没有仅以“预期 SHA 对象存在”代替路径或正文核验。逐项值见 [remote-verification.json](remote-verification.json)。

正文核验完成后，父线程开始更新任务卡和报告，准备单独的证据提交；这两份后续文档变化不改变本次固定源码提交的核验结果，已在 JSON 中单列。

`art` 子树仍为 `275f0a41206f3beb306fa45ebcea6151a8181f16`；`src/main/resources` 子树仍为 `2745eaa39ab5658042decbe99f16137c88fa0986`，均与基线相同。另有 17 个无关根条目 SHA/模式保持一致。此处由不可变树对象证明保留，未声称逐个下载未改的二进制资源。

## 前次文档问题已解决

1. `guidance_probe`、`server_glue_probe` 的早期记录已替换；现在 **14 项**记录都有执行命令、UTC 时间、返回码、探针 SHA-256、日志 SHA-256，并指向已交付的 `.txt`。所有远端日志与探针内容哈希、摘要均匹配。
2. [test-results.json](test-results.json) 已存在，恰好汇总相同 14 项记录，并保留 8 类 `NOT_RUN` 门禁。
3. 实施报告已把“不查询隐藏真值”限定为 RF 显示路径，并明确 EO/HMS 保留获准的独立输入；没有把旧 EO 定位分支误写成已删除。

已检查报告、证据 README、旧源码 fixture README 与任务卡中的本地相对 Markdown 链接，均能对应到交付文件。单探针 `NOT_RUN` 只描述该探针范围；例如 wire-only 未执行完整正文包，另有 packet 探针覆盖实际正文 codec，二者均不等于真实 Forge 网络验证。

## UI 与观测回归边界

此前独立复核通过：UI 1170 条及 15 文件语法检查，客户端适配 268 条，Wire 792 条，完整包 37219 条，观测 365 条，原航迹 106 条。客户端显示量程扩展不按旧型号距离门截断；RF 稳定提示由服务器 capture 状态与保守新鲜期决定；HMS 无 RF 时保留专用头瞄框，不伪造 capture=2。

关联修正后原观测/航迹/适配测试保持原文件与原期望，再次通过。实际 Kernel→Span→TrackFile 机动回归为 419 条；实际修改前生产文件负对照为 124 条；人为降低过程噪声的消融为 146 条，三者明确分开。修改前文件 SHA-256 `659b06c087e468717de802a5efe00b9deb503b45d4bbd946aa6d32219c79f764` 与修改前独立记录一致，属于尚未发布的真实工作文件，不是伪造历史版本。

本次远端验收未重新改动或测试生产代码。完整 Forge 依赖构建、reobf/seal、GPU/HUD 实际渲染、实飞与导引接管、原生弹体生成/碰撞/引信、专服/多人性能、JAR 打包部署和最终高度/武器包线联合标定仍未执行。后续仅证据提交及最终合并应分别验收。
