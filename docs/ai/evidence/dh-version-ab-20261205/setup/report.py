from pathlib import Path
import json,statistics,datetime
P=Path(__file__).resolve().parent;repo=Path('D:/CodexBuilds/radar-claude-1202');rows=json.loads((P/'comparison.json').read_text());by={r['label']:r for r in rows};assert len(rows)==6
pairs=[('A1','B1r'),('A2','B2'),('A3','B3')]
def f(v):return f'{v:.2f}'
lines=['# DH 2.4.5-b / 3.2.0-b：固定 R4 同航线实机对照','',
'日期：2026-12-05。执行/构建负责人：Codex；本轮没有修改生产源码，也没有重建 R4。源码固定为 `16d879e5f42bc18f574a6f418aeee0aa76371c99`，R4 封存 jar SHA-256 为 `597c8e02c3243ed4a475a8927793dd5ec7c6d29f13c0dd9021e755ce366ab27b`。报告分支 `verify/dh-version-ab-20261205`。','',
'## 结论','']
passAll=all(by[b]['acceleration']['low']>by[a]['acceleration']['low'] and by[b]['acceleration']['over50']<=by[a]['acceleration']['over50'] for a,b in pairs)
lines+=['三对是否均满足“加速段 1% low 提高、>50ms 帧数不增加”：**'+('是' if passAll else '否')+'**。'+('还须结合独立画面验收决定采用；本任务只测试上传，不部署。' if passAll else '本轮不能证明 DH 3.2 稳定改善高速变速的 low 帧，不能凭最好的一轮建议替换。正式包保留原状。'),'',
'测量航段三轮中位：平均109.79→111.85 FPS，1% low42.53→45.03 FPS；加速段1% low中位39.96→45.31 FPS，>50ms合计4→0。与此同时，最差单轮测量航段low38.74→36.27，最长帧59.96→75.99ms；这些波动不应被中位数掩盖。','',
'## 条件与口径','',
'- 顺序 A→B、B→A、A→B；A=DH 2.4.5-b，B=DH 3.2.0-b。第一对之间有一轮配置迁移失败的候选，明确剔除且保留原始证据。',
'- 六轮同一 R4 jar、同一冻结探针 `7985d294c574df2a9df2d1ee57dcd305a939178abe4de21b0f358ef30ff8edf5`；每轮新建独立世界，仅同一个 seed=742011 世界头，不预生成航线。真实 VS NOXES 载机、Create 座椅第三人称，进入新未加载区块后进行两次 210→20→210 m/s 变速。',
'- Windows 私有桌面真实渲染客户端，2560×1600、原版视距13、模拟距离6、DH64、4线程、水平/垂直HIGH，VSync开、120FPS上限、ImmediatelyFast fast_buffer_upload=true。Java21 Microsoft21.0.7、10547MiB、原有ZGC参数；spark自动采样关。',
'- “测量航段/flight”是阶段1..8；启动与起飞预热阶段0、最终着陆阶段9不混入。两次加速分别为阶段3和7。帧间隔使用同阶段连续runBegin，1% low=最慢ceil(帧数×1%)帧平均耗时的倒数；p99为最近秩。不是用平均FPS代替low。',
'- 全帧CPU/GPU/JFR诊断对两边相同，数值包含探针开销。GPU计时包含命令提交空隙；嵌套scope不得相加成总成本。独立截图两轮不计入六轮性能比较。',
'- 首轮A期间有官方下载网络任务；后续已结束。第一对间隔和无法完全消除的系统/温度波动都限制因果结论，所以以逐对可复现性判断，不把跨日基线当收益。','',
'## 逐对结果','']
for i,(a,b) in enumerate(pairs,1):
 x,y=by[a],by[b];lines+=['### 第'+str(i)+'对（'+a+' / '+b+'）','']
 for title,key in [('测量航段','flight'),('两次加速合计','acceleration'),('第一次加速','up1'),('第二次加速','up2')]:
  u,v=x[key],y[key];lines.append('- '+title+'：平均FPS '+f(u['fps'])+' → '+f(v['fps'])+'；1% low '+f(u['low'])+' → '+f(v['low'])+'；>50ms '+str(u['over50'])+' → '+str(v['over50'])+'；最长 '+f(u['maxMs'])+' → '+f(v['maxMs'])+' ms。')
 lines.append('')
lines+=['## 后台负载及恢复','',
'仅统计有效测量航段的JFR执行/原生采样。下列采样计数证明任务实际运行，不等于精确CPU占比；DH3.2会改变高速生成策略，工作量本来可能不同，必须同时看画面完整性。','']
for r in rows:
 bg=r['dhSamples'];rec=r['recovery'];lines.append('- '+r['label']+'：worldGeneration样本 '+str(bg.get('worldGeneration',0))+'，loadOrBuild样本 '+str(bg.get('loadOrBuild',0))+'；服务器有效TPS '+f(r['server']['effectiveTps'])+'；稳定接触地表/水面后客户端13圈已有区块补齐 '+(f(rec['clientLoaded13AfterStableSeconds'])+' s' if rec['clientLoaded13AfterStableSeconds'] is not None else '未观测到')+'，最终缺块数 '+str(rec['lastFull13Missing'])+'。')
lines+=['','这里“补齐”只证明客户端区块存在，不能直接当作所有地形网格已经清晰绘制。独立画面验收见 [visual-review.md](../evidence/dh-version-ab-20261205/visual-review.md)。','',
'## 无效轮与配置迁移','',
'直接复制旧DH配置首次启动3.2会从格式3重置为格式4：半径64→256、线程4→16、水平/垂直HIGH→MEDIUM，透明/雾/云等也变化。该轮B1虽END，参数不一致，所有性能结论剔除。已迁移168个共享设置，保持3.2格式4；每个有效轮结束回读全部共享设置确认未被改写。3.2删除的生成/SSAO等旧参数不能伪称完全同实现，完整差异与匹配模板随证据提供。',
'官方候选来源：[Modrinth 3.2.0-b 1.20.1](https://modrinth.com/mod/distanthorizons/version/FWGxbEM3)，下载SHA-512与官方元数据一致；候选SHA-256 `27cc6df2189e142671e4174ad7b2d773318b1b871758ec27756538947052a302`，原DH SHA-256 `e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2`。','',
'## 额外捕获的长帧线索','',
'A2的59.96ms帧重叠Flywheel `WaitGroup.await / ParallelTaskEngine.syncPoint` 等待41.67ms；紧邻54.45ms帧重叠VS碰撞路径 `ArrayList.grow` 的ZAllocationStall 19.54ms。同时间服务端等多个线程也有分配等待。这是等待发生的路径，不等于已确定主要内存分配来源；不能把这些帧都归因于DH锁。逐事件与逐帧时间对齐保存在 `stall-evidence.json`。 B2新版也有26.42ms的画面线程ZAllocationStall，路径为VMod的 `VEntityChangerWorldMenu.onRenderHUD` / Elementa约束分配，未形成>50ms帧。这些是等待受害路径，不足以确定最大分配者。台架画面带VMod结构选框/提示，两边一致；不能把该HUD负载直接推及所有普通飞行场景。','',
'## 稳定性与数据','',
'B1r已END并保存世界，但Render/Server主线程退出后仍有模组非daemon线程阻止JVM结束。保留线程转储；用户明确授权后只清理这种已保存残留。后续启动器同样只在END、证据落盘、Render/Server线程均消失且DestroyJavaVM等待时清理，并记录process-exit/cleanup-receipt。这是退出稳定性问题，不能把它记为正常退出或帧率改善。','',
'原始JFR、全帧/分段CSV、GC与安全点日志、实际DH配置、输入核对、截图、启动/分析工具、冻结探针和逐文件SHA见 [证据目录](../evidence/dh-version-ab-20261205/)。`manifest.json`逐项保存原始与压缩后校验值。可直接复算 `comparison.csv/json`。正式海猴模组包、原DH、options、DH配置与IF配置最终哈希均与测试前相同；没有覆盖正式包或真实存档。','',
'本轮没有给“所有游玩时段low稳定≥30”下结论；阶段0/9数据和更长帧均在原始记录内。旧R4主要分配来源与177ms根因也不因本次DH对照而宣告解决。']
lines += ['', '## 提交前检查', '', '文档链接检查未报新增断链，证据归档压缩前后SHA逐文件核对通过。workspace.py check仍因已有AGENTS_HANDOFF总字节超预算及四篇旧经验文档超过5KiB失败；本次只缩短自己的交接行，没有清理其他会话记录。DH反射自动检查未执行（该工作树未指定DH_JAR）；本轮依靠真实客户端启动与原始记录验证兼容性。生产源码未变，未重复运行整包构建。']
(repo/'docs/ai/tasks/2026-12-05-dh-version-ab-realgame.md').write_text('\n'.join(lines)+'\n',encoding='utf8')
print('Report written; visual review must be completed before push.')
