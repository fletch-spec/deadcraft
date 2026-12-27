# What a Deadlock effect is made of: python tools/fx-tree.py <hero> <effect name>
import sys, zipfile, re, os
z = zipfile.ZipFile(os.path.expanduser(f'~/Deadcraft/heroes/{sys.argv[1]}.dcfx'))
names = [n for n in z.namelist() if n.startswith('effects/')]
def show(path, deep):
    try: t = z.read('effects/'+path+'.kv3').decode()
    except KeyError: print('  '*deep+path+' (not in the pack)'); return
    rend = re.findall(r'_class = "(C_OP_Render\w+)"', t); tex = re.findall(r'resource:"([^"]+\.vtex)"', t)
    cps = sorted(set(re.findall(r'm_n\w*(?:ControlPoint|CP)\w* = (-?\d+)', t)))
    print('  '*deep+os.path.basename(path), rend, [os.path.basename(x)[:40] for x in tex][:3], 'cps', cps, re.findall(r'm_ConstantColor =\s*\[([^\]]*)\]', t)[:1], re.findall(r'm_flConstantRadius = (\S+)', t)[:1], re.findall(r'm_nMaxParticles = (\d+)', t)[:1], re.findall(r'm_n(?:OutputBlendMode|BlendMode) = "(\w+)"', t))
    for c in re.findall(r'm_ChildRef = resource:"([^"]+)"', t): show(c, deep+1)
for n in names:
    if os.path.basename(n) == sys.argv[2]+'.vpcf.kv3': show(n[8:-4], 0)
