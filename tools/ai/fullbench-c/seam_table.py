"""台架 C ②：把 seam.py 的 json 汇成 Markdown 表。用法：python seam_table.py <c2 结果目录>"""
import json, os, sys

root = sys.argv[1]
conds = ['noon', 'dusk', 'midnight', 'rain', 'thunder']
names = {'noon': '正午', 'dusk': '黄昏', 'midnight': '午夜', 'rain': '雨', 'thunder': '雷'}
kinds = [('RM', '真实/网格'), ('RD', '真实/DH'), ('DM', 'DH/网格'), ('RMb', '真实/网格（带外）')]
print('| 机位 | jar | 时段 | 交界 | 计入列 | 逐列比中位 | p10–p90 | 合并比 | 外侧 sRGB | 内侧 sRGB | 内侧（网格关）Y | 0.9–1.1 |')
print('|---|---|---|---|---|---|---|---|---|---|---|---|')
for site in ['water', 'land']:
    for jar in ['fz', 'af']:
        d = os.path.join(root, f'{jar}-{site}')
        for c in conds:
            p = os.path.join(d, c + '.json')
            if not os.path.exists(p):
                continue
            r = json.load(open(p))
            for k, kn in kinds:
                n = r.get(k + '_columns', 0)
                if not n:
                    continue
                v = r[k + '_ratio_col_median']
                ok = '是' if 0.9 <= v <= 1.1 else '否'
                so = r.get('srgb_DM_mesh' if k == 'DM' else 'srgb_outer', '')
                si = r.get('srgb_DM_dh' if k == 'DM' else ('srgb_inner_beyond_band' if k == 'RMb' else 'srgb_inner'), '')
                yo = r.get(k + '_Y_inner_meshoff', '')
                print(f"| {'水' if site == 'water' else '陆'} | {'冻结' if jar == 'fz' else 'after'} | {names[c]} | {kn} | {n} | {v} | {r[k + '_ratio_col_p10_p90'][0]}–{r[k + '_ratio_col_p10_p90'][1]} | {r[k + '_ratio_pooled']} | {so} | {si} | {yo} | {ok} |")
