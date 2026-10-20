# 整合线语义合并断点（文本无冲突、合起来编不过）

- 2026-10-16；范围：`integrate-20261014` 多分支合入。
- 症状：`6f2fb0c` 整合线编不过：`BenchTaovSpawner.java:62/66`、`BenchRunner.java:305` 找不到 `IffRegistry.set`。
- 已证根因：N0（`n0-iff-persist`）删除 `IffRegistry.set` 改为持久化接口；EW-11（`ew11-ai-benchmark`）在 N0 之前开分支并调用 `set`。两支各自编过，git 文本合并无冲突，合并后无人整树编译（本会话无 MC 库，只跑 Python 替身测试，替身不含 bench 调用方）。
- 修复：W3 `fad627c` 改为 `IffRegistry.setTransient`（只写内存，不写 SavedData，合 EW-11 原意）。合入 `5dacb7b`。
- 防再犯：每次合并后对 `git diff <上次整树编过的基线> HEAD` 扫"被删/改签名的公开方法仍被调用"（被删方法名 → `git grep '类名.方法('`）；改签名逐个核调用方。无法整树编译时这是最低门槛；部署构建（`reobfJar`）仍是唯一真编译。
- 验证：编译通过=否（本机无库）；桩编译对照修前 3 处 cannot find symbol、修后通过；全整合线同类扫描仅此一处。运行待验。
- 2026-10-17 复发（另一形态，"本地树覆盖"）：`4814c0bf`「Keep the live … integrate tree」把本机旧工作树整份提交到 `e2e467dc` 之上，回退了 J7/J8/J5/J2 接线与 `5cf25e65` 复审修复、W4 的 RWR 感知填充，并带进读全局辐射源表的 ARM 选源（违公平红线）。修复 `fix-grok-clobber`：逐文件找本地树最近祖先做三方合并，再正向打到整合线头。**规矩：同步整合线只用 `git fetch` + `git merge`（或 rebase 自己的提交），禁止把本地工作树整份拷贝/覆盖提交；提交前 `git diff --stat origin/<分支>` 看删除行，异常大就停。**
