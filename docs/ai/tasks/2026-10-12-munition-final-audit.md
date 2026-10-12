# G0–G4代码验收与修复

Owner GPT；实施中。用户要求检测、修复并收尾。基线Grok G4 HE/AP，kind0–5，主353/弹药5/schema3；部署hash7E4163263629ACC14B3316B369F9F20AD3268F27C910033EF4E1E50B8C65DA51。范围不扩未迁移弹种，G0保留用户通过结论。完整备份：backups\munition-final-audit-20261012-225749。

已确认：模块弹每tick重复装配解析；受管模块弹尾烟缺入口；G3原trail寻的截获被早退跳过，MGS按level.getEntity查找会丢远距虚拟弹；模块点火被5Hz观测错峰延迟。继续核查与回归。
