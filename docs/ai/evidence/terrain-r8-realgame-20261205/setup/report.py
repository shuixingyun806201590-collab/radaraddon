from pathlib import Path
import json,statistics
P=Path(__file__).resolve().parent;R=Path('D:/CodexBuilds/radar-claude-1202');rows=json.loads((P/'comparison.json').read_text());assert len(rows)==6
by={r['label']:r for r in rows};pairs=[('A1','B1'),('A2','B2'),('A3','B3')]
rec={l:json.loads((P/(l+'-result.json')).read_text()) for l in by}
f=lambda v:f'{v:.2f}'
L=['# PR26 / R8：固定DH的三对同航线实机验证','',
'日期：2026-12-05。执行/构建负责人：Codex。候选PR26@00573178d18873bd1ccb704eb4d24f0d71cc4af8；完整reobfJar和seal通过，dirty=false，jar SHA-256 af7c3f4194c990ff048ed765e36b42fdb659eda88c9a0854b87aade5d93b9af6。基线16d879e5，jar SHA-256 597c8e02c3243ed4a475a8927793dd5ec7c6d29f13c0dd9021e755ce366ab27b。测试分支verify/terrain-r8-20261205。没有修改生产代码或合并PR，也没有替换正式包。','',
'## 结论与适用范围','']
for key,title in [('flight','测量航段'),('acceleration','两次加速合计')]:
 a=[by[x][key] for x,y in pairs];b=[by[y][key] for x,y in pairs]
 L+=['- '+title+'三轮中位：平均FPS '+f(statistics.median(x['fps'] for x in a))+' → '+f(statistics.median(x['fps'] for x in b))+'；1% low '+f(statistics.median(x['low'] for x in a))+' → '+f(statistics.median(x['low'] for x in b))+'；>50ms合计 '+str(sum(x['over50'] for x in a))+' → '+str(sum(x['over50'] for x in b))+'；low逐对改善 '+str(sum(by[y][key]['low']>by[x][key]['low'] for x,y in pairs))+'/3。']
L+=['','这轮同时改两处，只能证明组合候选的整机表现；GPU pass、地图调用路径用于局部解释，不能替代单项控制组。三对样本不足以保证所有游玩场景low稳定≥30。阶段0启动/接近、阶段9地表恢复单列在原始数据，未混入测量航段。','',
'## 固定条件','',
'- DH2.4.5-b固定，原版13、模拟6、DH64、DH线程4、HIGH质量、VSync开、120帧上限、2560×1600，IF fast_buffer_upload=true、spark自动关。保留原10547MiB/Java21.0.7/ZGC参数。正式配置以本轮实读为准。',
'- 同一冻结性能探针7985d294c574df2a9df2d1ee57dcd305a939178abe4de21b0f358ef30ff8edf5，同seed742011的新世界头，真实VS载机与Create座椅第三人称，私有桌面，单MC串行。两次210→20→210m/s变速进入新地形；顺序A1 B1 B2 A2 A3 B3。',
'- 使用同阶段连续runBegin间隔，1% low是最慢ceil(n×1%)帧的平均耗时倒数。测量阶段1..8，两次加速3/7。固定原有JFR诊断；额外分配诊断和截图轮排除于FPS成绩。温度、调度与生成时序仍有波动，所以报告逐对数据。','',
'## 逐对结果','']
for i,(a,b) in enumerate(pairs,1):
 L+=['### 第'+str(i)+'对 '+a+'/'+b,'']
 for key,title in [('flight','测量航段'),('up1','第一次加速'),('up2','第二次加速'),('acceleration','两次加速合计')]:
  x,y=by[a][key],by[b][key];L+=['- '+title+'：平均FPS '+f(x['fps'])+' → '+f(y['fps'])+'；1% low '+f(x['low'])+' → '+f(y['low'])+'；>50ms '+str(x['over50'])+' → '+str(y['over50'])+'；最长 '+f(x['maxMs'])+' → '+f(y['maxMs'])+'ms。']
 L+=['']
L+=['## 局部成本与后台负载','',
'G/W是远景地形与水面两遍的整段GPU查询均值，包含启动/恢复及提交空隙，仅作机制旁证；不与嵌套CPU范围相加，不冒充加速段独占GPU时间。','']
for a,b in pairs:
 x,y=rec[a]['summary'],rec[b]['summary'];gx=x['gpuAllSession'];gy=y['gpuAllSession']
 L+=['- '+a+'/'+b+'：G '+f(gx['G']['meanMs'])+' → '+f(gy['G']['meanMs'])+'ms，W '+f(gx['W']['meanMs'])+' → '+f(gy['W']['meanMs'])+'ms；测量航段画面线程CPU均值 '+f(x['flight']['renderCpuMeanMs'])+' → '+f(y['flight']['renderCpuMeanMs'])+'ms。']
L+=['']
for r in rows:
 recovery=r['recovery'];L+=['- '+r['label']+'：DH后台样本 '+str(r['dhSamples'])+'；有效TPS '+f(r['server']['effectiveTps'])+'；稳定接触地表/水面后13圈区块补齐 '+str(recovery['clientLoaded13AfterStableSeconds'])+'秒，末次缺块数 '+str(recovery['lastFull13Missing'])+'。']
L+=['','样本计数不是CPU百分比。区块存在不等于每块网格已经绘完。绘制与分配取证、后续优先级见下文。','']
notes=P/'findings.md';assert notes.exists(),'Finish evidence-based findings first';L += [notes.read_text(encoding='utf8'),'','## 原始证据与检查','',
'[原始记录、JFR、逐帧CSV、配置与脚本](../evidence/terrain-r8-realgame-20261205/)；[画面对照](../evidence/terrain-r8-realgame-20261205/visual-review.md)。manifest保存压缩前后SHA。候选初次构建因768MiB Gradle堆GC thrashing中止，改构建堆3GiB后通过；游戏堆未改。测试残留只在END/保存完成且画面与服务端线程退出后按授权清理，记录退出凭据。正式包/配置最后回读必须与测试前一致。']
(R/'docs/ai/tasks/2026-12-05-terrain-r8-realgame.md').write_bytes(('\n'.join(L)+'\n').encode())
print('Report written')
