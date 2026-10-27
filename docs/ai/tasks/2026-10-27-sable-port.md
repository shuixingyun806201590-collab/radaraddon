# PORT-121-SABLE 长期迁移

- 来源：用户2026-10-27授权独立GitHub分支迁移至MC1.21.1/NeoForge/Aeronautics/Sable。
- 执行/构建负责人：本任务Codex。审查：待独立审查，未标记通过。
- 基线：integrate-20261014@1b30ba26e4fa826d6dfe56c902b44a606cc9692f；分支port/1.21.1-sable。
- 首日范围：审计、工期、计划、工具；禁止部署/合并/真实存档操作。源码功能迁移尚未开始。
- 相关技术卡：TK-001、TK-006已读；爆点必须世界坐标、TAOV唯一持杆及单位/生命周期必须保留。不以日志隐藏/额外坐标修补代替正确边界。
- 文件owner：本任务持有docs/migration/1.21.1-sable、此卡、tools/ai/audit_sable_port.ps1；后续授权工具链试验新增probes/sable-api及.gitignore对应例外，仍仅独立port分支。
- 唯一计划：[迁移入口](../../migration/1.21.1-sable/README.md)，内含证据、接口矩阵、不可删验收、每日日志、下一步。
- 首日验收：精确refs/规模/差异/风险可重查；分支提交推送读回；实测与未运行严格分开。
- 自检：统计脚本通过；Java环境检查失败；无游戏代码变更，不打包。Python workspace检查未运行（环境无Python）。
- 审查结论：待审，不自审通过。
