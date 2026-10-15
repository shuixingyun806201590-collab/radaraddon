# C5 支付阶段 P 结果

- 分支：`cr-ds-blocks`。未合 `main`，未打包，未推远端。
- 依据：`06-payment.md`（提交 79e640c）。仓库传输和 TAOV 登记不在本轮。

## 代码

- 报价仍由 `DsSpawnQuote.quote` 出。支付只走 `DsPaymentService.pay`：预检失败不动钱；同一请求只扣一次；放置失败在同一次调用里退回同额，记录价格为 0。
- 记录在世界存档 `radaraddon_ds_workbench_payments`。登录和周期 tick 只续接绑定，不扣款、不退款。超时记 `STUCK`。
- 管理员命令 `/dsworkbench payments list|resolve <id> refund|keep|delete-ship` 是支付调用之外唯一能退券的入口。
- 旧 `ds-ai-v2/payments/*.properties` 导入后改名为 `.migrated`。`TAKEN`/`RESERVED`/`UNKNOWN`/`REFUNDING` 变成 `STUCK`，不自动退款。
- 货物未剥离不出价。换船差价为负时收费 0。
- 已删除 `DsPaymentJournal`、`DsSpawnReceipt` 和登录自动退款。
- `python tools/ai/test_ds_payment.py` PASS 12。`compileJava --offline` 通过。

## 游戏实测

G-P1、G-P2、G-P3、G-P4、G-P5 都未验。

## 返修（审查 59ba86d 之后）

- 只有账本证明没有船，才在同一次调用里退回同额。船还在但绑定没完成时不退券，记 `BIND_PENDING`。放置异常记下请求号和异常类。
- `/dsworkbench payments resolve` 的退款只退给记录里的在线玩家，而且只退一次。控制台执行，或玩家不在线，不改状态，也不报已退。
- 停服和卸载世界时清空挂架缓存和支付限频。旧支付文件只有导入成功才标成已迁。
- 积木文本走现有工坊通道分片上传。服务端重编译，失败回诊断，成功存成修订 1 的新用户模块。主协议仍是 353。界面等服务器回包后才显示已交给服务器。
- `test_ds_payment.py` PASS 18。`test_ds_v2_gap_review.py` PASS 29。`compileJava --offline` 通过。未合 main，未打包。G-P1 到 G-P5 仍未验。
