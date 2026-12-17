# 登录报无效玩家数据且连接关闭

2026-12-18 guard-50。[海猴复现与验证](../../docs/ai/tasks/2026-12-18-arch-login.md)。

先看服务端 Couldn't place player in world 前的事件异常。本例为 Architectury 在 PlayerLoggedInEvent 同步频道时写入 null，删玩家文件无助于网络表。注册日志没有 null 仍不能排除 HashMap 实际键数与 size 不一致。同步应保留原表引用，按实际键迭代复制后再写数量，不能写完数量才跳过坏 ID。只在已核验的目标版本织入。
