# EW-02 整合包构建部署（含 EW-01）

> 给执行者：照步骤做，每步留输出。任何一步不符就停下写在第 6 段，不要"差不多"继续。
> 一次部署零偏差 +10；部署非整合线 jar −10。

- 状态：草稿（审卡：修后开工；等 EW-01 合进整合线）
- 来源：[PL-001](../plans/PL-001-review-20261015.md) #2
- 执行：Grok 4.6 / xhigh（唯一部署者）；允许替代：无
- 准入：本机 D:/5、三包目录可写、能推送 GitHub
- 审查：Claude Opus 5.5 / 高（核对提交号与 SHA）
- 基线：`integrate-20261014` 在 EW-01 合并后的提交（由 Opus 合并时写在这里：`______`）
- 部署：本卡即部署
- 相关技术卡：TK-001（"用 jar 里有没有某类判断版本"是无效试法）
- 不许碰：任何源码；整合线以外的分支

## 1 目标
三包（海猴、TAOV2 Sea Power、2.3c）跑同一个、来自整合线、身份可查的 jar。

## 2 已证事实
- 10-14/15 三包被非整合线 jar 覆盖过，部署日志全是"推断"（[deploy-log](../deploy-log.md)）。
- 10-15 海猴 00:36 局跑协议 356 的 jar，提交未知；无法判断"打船不掉块"是否已修。

## 3 步骤
1. 确认游戏和服务器都已退出（运行中替换 jar 会导致类加载崩溃）。
2. `git fetch origin && git checkout --detach <第 1 段基线提交>`；`git status --porcelain` 必须为空。
3. `gradlew reobfJar --offline`（环境见 [AGENTS_DEV_ENV](../../../AGENTS_DEV_ENV.md)），确认 sealCores 成功；产物 `build/libs/early-warning-1.0.0.jar`；`unzip -p … radaraddon/build.properties` 的 commit 与基线前 12 位一致、`dirty=false`。
4. 每个包：删 `mods/radar-standalone-1.5.5.jar`（只删这一个文件名），拷入新 jar。
5. `python tools/ai/workspace.py deploy-log --commit <基线提交> --note "EW-02 整合包 1.0.0"`；必须成功（工具会核对 jar 内提交）。
6. 推送 deploy-log 改动到整合线（只改 `docs/ai/deploy-log.md`）。
7. 启动海猴一次进世界，复制 `latest.log` 中 `Early Warning 1.0.0 build=` 那一行贴到第 6 段，退出。

## 4 验收（不许删改）
- 三行部署记录：同一 SHA256、提交号与基线一致、协议列含 `main=356 eo=4`。
- 三包 mods 里只有 `early-warning-1.0.0.jar`，无 `radar-standalone-*`。
- 第 7 步日志行与基线提交一致。
- 之后把 [整合卡](2026-10-14-integrate-jar.md) 的实测清单交给用户（PL-001 #3–#5）。

## 5 自检
- [ ] 第 2 步工作树干净
- [ ] 第 3 步 build.properties 内容
- [ ] 第 5 步工具输出
- [ ] 第 7 步日志行

## 6 结果（执行者填）

## 7 风险
- 专用服若存在，未同步要写明"未同步"。

## 8 审查结论（审查者填）

**审卡 2026-10-15 Opus 5.5：修后开工**（详见 [审卡记录](../reviews/2026-10-15-ew-card-review.md)）。作者改卡后，等 EW-01 合进整合线再开工：
1. 高：第 2 步在共享的 D:/5 里 detach，可能毁掉或带进其他会话没提交的改动；而 `libs/`、`tools/seal/` 不入库，新 worktree 又封不了包。要写死"porcelain 非空就停，不准 stash/reset"，或者给出 worktree + `mklink /J` 挂 libs 和 seal 的方案。
2. 中：第 6 步不能在 detached HEAD 上提交。拷完 jar 先 `git switch integrate-20261014 && git pull --ff-only`，再跑 deploy-log，只提交 deploy-log。
3. 中：EW-01 验收 5 里的模组列表、旧存档、F3+C 崩溃报告三项，要加进第 7 步或交给用户的实测清单。
4. 低：验收里的协议改成"与基线源码常量一致"；遇到别的 `radar-standalone-*.jar` 就停下报告，不要自己删。

**复审 2026-10-15 Fable 5.1：驳回（卡身未按审卡意见改）**（[复审记录](../reviews/2026-10-15-ew-card-rereview-fable.md)）。第 3、4 段仍是审卡前的内容：共享目录 detach、detached HEAD 提交、写死协议、只删一个文件名、EW-01 验收 5 无落点。作者按复审记录 6 条改第 3、4、7 段（专用 worktree + `mklink /J` 挂 `libs`/`tools/seal`、porcelain 非空即停且禁 stash/reset、切回整合线再提交 deploy-log、加三项游戏内核对、协议改"与基线常量一致"、Windows 用 python zipfile 读 build.properties、专用服写明未同步）。改完把第 3 段给复审者看即可，不整卡复审。**未通过前不发 Grok。**
