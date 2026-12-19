"""Astra / precision seismic station. python design.py [--board] (Pillow, optional NumPy)."""
import argparse

import json
from itertools import product
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent
PREFIX = "exploration_v2_"
BLOCK = "ores_and_drills:block/" + PREFIX
# Shared material ramps: rolled steel, ochre, drawn copper, scope glass and brushed zinc.
HEX = dict(zip("0123456789AB", """
11161d 1b222a 262f38 323d47 414e58 52616a 65747a 7c898b 99a4a1 b7bfb4 d9dbca f1f0dc
""".split()))
HEX.update(zip("abcdefgh", "513825 77512a 99672e b88135 d39d42 e4b858 f7d77f fff5cb".split()))
HEX.update(zip("ijklm", "502d27 80432d aa5e39 d18451 f4b378".split()))
HEX.update(zip("opqrst", "123037 1c525a 26767a 41aaa3 84ddc2 d6ffe1".split()))
HEX.update(zip("CDEFG", "727e83 899599 969fa1 a3acad c0c6c2".split()))
PAL = {k: bytes.fromhex(v) for k,v in HEX.items()}


class Patch:
    """An unscaled rectangle of hand-addressable texels."""
    def __init__(self, w, h, c):
        self.w, self.h = w, h
        self.rows = [[c]*w for _ in range(h)]

    def fill(self, x, y, w, h, c):
        assert 0 <= x <= x+w <= self.w and 0 <= y <= y+h <= self.h, (self.w,self.h,x,y,w,h)
        for j in range(y, y+h):
            self.rows[j][x:x+w] = [c]*w
        return self

    def ink(self, x, y, *strings):
        for j,s in enumerate(strings,y):
            for i,k in enumerate(s,x):
                if k != '.':
                    self.fill(i,j,1,1,k)
        return self

    def rim(self, a, b, d=0):
        w,h = self.w-2*d,self.h-2*d
        self.fill(d,d,w,1,a).fill(d,d,1,h,a)
        self.fill(d,d+h-1,w,1,b).fill(d+w-1,d,1,h,b)
        return self

    def image(self):
        return Image.frombytes("RGB",(self.w,self.h),b''.join(PAL[c] for r in self.rows for c in r))


def surface(style,w,h):
    p = Patch(w,h,'3')
    f,ink = p.fill,p.ink
    def bolts(light='8', shade='1'):
        for x in (1,w-2):
            for y in (1,h-2):
                ink(x,y,light)
                if y+1<h-1:
                    ink(x,y+1,shade)

    if style in ('zinc','lid','bezel'):
        f(0,0,w,h,'F' if style=='lid' else 'E')
        for x,y,n,c in [(2,1,7,'G'),(10,3,5,'D'),(1,4,4,'F'),(4,6,6,'D'),
                        (11,8,4,'F'),(1,10,7,'D'),(7,11,5,'G'),(3,13,4,'D')]:
            if x<w-1 and y<h-1:
                f(x,y,min(n,w-1-x),1,c)
        p.rim('G','5')
        if min(w,h)>3:
            bolts('5','G')
        if style=='bezel':
            f(2,h-1,w-4,1,'C')
        if style=='lid' and w==6:
            for y in (5,7,9,11):
                ink(1,y,'C55C','FGGF')
    elif style=='target':
        # Recessed datum ring. The four index marks line up with the shoe centreline.
        ink(0,0,'GFFFFFFFFFFFFD',
                'F4EEEE66EEEE45',
                'FEEED4224DEEE5',
                'FEED2lmml2DEE5',
                'FED2moqqom2DE5',
                'FE4looooool4E5',
                'C62mqoBBoqm26C',
                'C62mqoBBoqm26C',
                'FE4looooool4E5',
                'FED2moqqom2DE5',
                'FEED2lmml2DEE5',
                'FEEED4224DEEE5',
                'F4EEEE66EEEE45',
                'D5555555555554')
    elif style=='dial':
        ink(0,0,'GGGGGF','GFEEEF','F5225E','52AA25','2AAlA2','2Al6A2','52AA25','F5225E','GFEFEC','DCCCC5')
    elif style=='selector':
        ink(0,0,'GGGGGF','GFEFEF','F5225E','F2ff2F','E5225E','FEEEEF','G2442F','F2782E','E5225F','DCCCC5')
    elif style=='radiator':
        f(0,0,w,h,'2')
        p.rim('6','1')
        for x in range(2,w-1,2):
            f(x,1,1,h-2,'5').fill(x+1,1,1,h-2,'1')
    elif style=='patchbay':
        f(0,0,w,h,'4')
        p.rim('6','2')
        f(3,1,10,7,'1')
        ink(4,2,'lkkj..ms','j..l..pq','j.4lkkkj','mlk...4j','..jklmlk')
        bolts()
    elif style=='pad':
        f(0,0,w,1,'l').fill(0,1,w,1,'j')
        for x in (1,w-2):
            ink(x,0,'8','3')
    elif style=='anchor':
        f(0,0,w,h,'5')
        p.rim('8','2')
        for x in (1,w-3):
            for y in (0,h-2):
                ink(x,y,'A7','53')
    elif style=='spring':
        for y in range(h):
            f(0,y,w,1,'4142'[y])
        f(0,0,1,h,'5').fill(w-1,0,1,h,'2')
    elif style=='damper':
        ink(0,0,'5FEEC3','42ll22','32kj22','233332')
    elif style=='steel':
        f(0,0,w,h,'5')
        p.rim('7','2')
        if h>=5:
            bolts('8','3')
    elif style=='bus':
        f(0,0,w,1,'l').fill(0,1,w,1,'j')
        if w>3:
            ink(0,0,'mk','kj')
            ink(w-2,0,'lk','ji')
    elif style=='vent':
        p.rim('G','5')
        f(1,1,w-2,1,'C')
        for x in range(2,w-1,3):
            ink(x,1,'44')
    elif style=='cradle':
        f(0,0,w,1,'4').fill(0,1,w,1,'1')
        for x in (1,w-4):
            ink(x,0,'676','343')
    elif style=='chrome':
        for y in range(h):
            ink(0,y,'5AG4')
    elif style=='fold':
        f(0,0,w,1,'5').fill(0,0,1,1,'7').fill(w-1,0,1,1,'3')
    elif style=='seal':
        f(0,0,w,h,'1')
    elif style=='platen':
        f(0,0,w,1,'8').fill(0,1,w,1,'k').fill(0,2,w,1,'2')
        if w>=6:
            for x in (1,w-3):
                ink(x,0,'76','43','11')
            ink(w//2-1,1,'mm')
    elif style=='shoe':
        f(0,0,w,h,'6')
        f(0,0,1,h,'8').fill(w-1,0,1,h,'4')
        if h>2:
            for x in (0,w-2):
                for y in (0,h-2):
                    ink(x,y,'A7','42')
    elif style=='sole':
        f(0,0,w,h,'2')
        for x in range(1,w,3):
            f(x,0,1,h,'1')
    elif style in ('iron','deck','rubber','armour'):
        hi,mid,lo,cut = {'iron':'4321', 'deck':'5432', 'rubber':'3210',
                         'armour':'7653'}[style]
        f(0,0,w,h,mid)
        if min(w,h)>1:
            p.rim(hi,cut)
        for x,y in [(2,2),(8,5),(4,10),(1,7),(10,9)]:
            if x+2<w and y<h-1:
                f(x,y,2,1,lo)
    elif style=='track':
        ink(0,0,'5555555544555554','3222222222222222','1111000000001111')
    elif style=='toe':
        ink(0,0,'55555554','22222222','11111111')
    elif style=='pipe':
        for y in range(h):
            ink(0,y,'lkj'[:w])
        ink(0,0,'mlk'[:w],'lkj'[:w])
        if h>3:
            ink(0,h-2,'654','221')
    elif style=='bend':
        f(0,0,w,1,'l').fill(0,1,w,1,'k').fill(0,2,w,1,'j')
    elif style=='copper':
        f(0,0,w,h,'k').fill(0,0,1,h,'l').fill(w-1,0,1,h,'j')
    elif style=='clamp':
        f(0,0,w,h,'4').rim('7','2')
    elif style=='manifold':
        p.rim('6','1')
        f(2,2,w-4,6,'2')
        for x in (3,6,9):
            f(x,2,1,6,'4').fill(x+1,2,1,6,'1')
        bolts()
    elif style=='socket':
        ink(0,0,'4566666653',
                '6810000182',
                '510jllj012',
                '50jkmmlj02',
                '50kl11mk02',
                '50jk00lj02',
                '50ijlkji02',
                '410ijji012',
                '3710000172',
                '2221111221')
    elif style.startswith('lamp'):
        # The trigger, trace and graticule all live on the same switchable sheet.
        ink(0,0,'7888888888888885',
                '6311111111111132',
                '41ooopooopoooo12',
                '41ooopooopoooo12',
                '41pppppppppppp12',
                '41ooopooopoooo12',
                '41ooopooopoooo12',
                '5311111111111132',
                '3555555555555552')
        ink(2,2,'....s.....ff','...sr..s..bb','sss.r..rr.ss','....rs.r.s..','.....ss.....')
        if style=='lamp_off':
            dim = dict(zip('oprsfb','0oqq53'))
            for y in range(2,7):
                for x in range(2,14):
                    p.rows[y][x] = dim[p.rows[y][x]]
    elif style=='scope':
        ink(0,0,'677777765','580000083','41ppqpp12','41oosoo12','41orsro12',
                '41rposr12','41ooooo12','521111122','47rso4472','222333321')
    elif style=='coil':
        for y in range(h):
            ink(0,y,('2ijkj1','3klml2','3jklk2')[y%3])
    elif style=='scanner':
        ink(0,0,'511115','2qssq2','1prrp1')
    elif style=='array':
        ink(0,0,'777777777665','581010101083','43s4s4s4s432','43q3q3q3q332',
                '471111111172','222333333321')
    elif style=='paper':
        ink(0,0,'67777765','41AAAA12','41A6AA12','416A6A12',
                '41AA9612','41999912','48111182','22222221')
    elif style=='sample':
        for y in range(h):
            ink(0,y,'2qsrop' if y<3 else '1prqoo')
        ink(0,h-2,'2klkj1','122221')
    elif style=='optics':
        ink(0,0,'6777765','5800083','41pqp12','41sts12','41pqp12','4711172','2222221')
    else:
        raise ValueError(style)
    return p.image()


# Face coordinates follow vanilla FaceBakery. The first pair is the face normal.
AXES = {'north': (2,-1,0,-1,1,-1), 'south': (2,1,0,1,1,-1),
        'east': (0,1,2,-1,1,-1), 'west': (0,-1,2,1,1,-1),
        'up': (1,1,0,1,2,1), 'down': (1,-1,0,1,2,-1)}
BASE = 'base'
EMITTER = 'emitter'
STROKE = 3


def assembly():
    parts = []
    group = BASE

    def box(name, a,b, sides='iron', top='deck', bottom='rubber', **faces):
        paint = dict.fromkeys(AXES,sides)
        paint.update(up=top,down=bottom)
        paint.update(faces)
        parts.append((group,name,a,b,paint))

    for x in (0,24):
        side = 'west' if x==0 else 'east'
        for z in (0,16):
            box('Isolation skid',(x,0,z),(x+8,3,z+16),'track','deck',north='toe',south='toe')
        for z in (0,24):
            box('Ground contact plate',(x,3,z),(x+8,5,z+(8 if z==0 else 6)),'pad','anchor')
        box('Shear block',(x+1,5,2),(x+7,8,8),'spring','deck')
        box('Damping pack',(x+1,8,3),(x+7,12,8),'spring','armour',north='damper')
        box('Saddle',(x,12,4),(x+8,14,8),'steel','armour')
        # Wide instrument cheeks carry the console directly on the isolators.
        cx = 2 if not x else 24
        box('Meter housing',(cx,14,5),(cx+6,24,21),'zinc','lid',
            north='dial' if not x else 'selector', **{side:'radiator'})
        box('Louvered brow',(1 if not x else 30,21,6),(2 if not x else 31,24,21),
            'zinc','lid',**{side:'vent'})
        box('Rear gusset',(cx,13,21),(cx+6,21,26),'steel','deck')
        # External induction loop with an open centre over the radiator fins.
        sx = 0 if not x else 30
        for y in (14,19):
            box('Induction bus',(sx,y,7),(sx+2,y+2,23),'bus','copper')
        for z in (7,21):
            box('Bus return',(sx,16,z),(sx+2,19,z+2),'pipe','copper')
        for z in (10,18):
            box('Insulated tie',(sx,16,z),(sx+2,19,z+1),'clamp')
        # The two FE centres are fixed at (8,8) and (24,8) on the rear plane.
        bx = 0 if not x else 16
        mx = 1 if not x else 19
        box('Power manifold',(mx,5,24),(mx+12,13,30),'iron','deck',north='manifold')
        box('Power socket',(bx+3,3,30),(bx+13,13,32),'rubber','armour',south='socket')
        rx = 8 if not x else 21
        box('Copper riser',(rx,13,27),(rx+3,21,30),'pipe','copper')
        box('Cable keeper',(rx-1,15,30),(rx+4,17,31),'iron','deck',south='clamp')
        box('Return elbow',(rx,18,26),(rx+3,21,27),'bend','copper')

    box('Galvanized signal console',(8,14,5),(24,25,21),'zinc','lid',north='bezel')
    box('Seismograph',(8,15,3),(24,24,5),'steel','armour',north='lamp')
    box('Survey datum',(9,25,9),(23,26,23),'steel','target')
    box('Service panel',(8,23,21),(24,25,26),'zinc','lid')
    box('Signal conditioner',(8,14,21),(24,23,26),'steel','deck',south='patchbay')
    box('Suspension cradle',(9,12,9),(23,14,23),'cradle','armour')
    box('Sliding piston',(14,9,14),(18,12,18),'chrome')

    group = 'upgrade_1'
    box('Geophone receiver',(25,3,8),(31,13,17),'iron',east='scope')
    box('Receiver hood',(24,13,8),(32,14,17),'armour')
    group = 'upgrade_2'
    box('Pulse transformer bed',(25,3,17),(31,5,23),'deck')
    box('Exciter winding',(25,5,17),(31,12,23),'coil')
    box('Ferrite return',(24,12,17),(32,13,24),'armour','deck')
    group = 'upgrade_3'
    box('Rangefinder base',(25,24,6),(29,25,10),'rubber')
    box('Rangefinder slit',(24,25,5),(30,28,11),'scanner','rubber')
    box('Rangefinder visor',(24,28,5),(31,29,11),'armour')
    group = 'upgrade_4'
    box('Array support',(25,24,13),(29,25,19),'rubber')
    box('Phased array',(24,25,12),(30,31,24),'iron','deck',east='array',west='array')
    group = 'analyzer_1'
    box('Strip chart recorder',(1,3,16),(7,11,24),'iron','deck',west='paper')
    box('Recorder cover',(0,11,16),(8,12,24),'armour')
    group = 'analyzer_2'
    box('Sample rack',(1,3,9),(7,5,15),'deck')
    box('Reference cells',(1,5,9),(7,12,15),'sample','deck')
    box('Cell seal',(0,12,8),(8,13,16),'armour')
    group = 'analyzer_3'
    box('Spectrometer plinth',(2,24,7),(7,25,20),'rubber')
    box('Optical cell',(1,25,7),(8,32,14),'iron','armour',west='optics',north='optics')
    box('Reference coil',(1,25,14),(7,30,20),'coil')
    box('Coil cover',(1,30,14),(7,31,20),'armour')

    group = EMITTER
    # A single broad, clipped-corner platen. Nothing below the flat wear surface.
    box('Pressure shoe',(9,6,10),(23,9,22),'platen','shoe','sole')
    for z in (8,22):
        box('Pressure shoe edge',(11,6,z),(21,9,z+2),'platen','shoe','sole')
    # Hollow folds slide over the fixed piston with a pixel of radial clearance.
    for y,r,finish in [(9,6,'fold'),(10,5,'seal'),(11,6,'fold')]:
        for z0,z1 in ((16-r,13),(19,16+r)):
            box('Bellows lip',(16-r,y,z0),(16+r,y+1,z1),finish,'deck')
        for x0,x1 in ((16-r,13),(19,16+r)):
            box('Bellows cheek',(x0,y,13),(x1,y+1,19),finish,'deck')
    return parts


def coords(a,b):
    return product(*(range(i,j) for i,j in zip(a,b)))


def wall(a,b,normal,sign):
    lo,hi = list(a),list(b)
    lo[normal] = b[normal] if sign>0 else a[normal]-1
    hi[normal] = lo[normal]+1
    return coords(lo,hi)


def verify(parts):
    occupied = {}
    groups = {}
    for key,name,a,b,_ in parts:
        assert all(0<=i<j<=32 and j-i<=16 for i,j in zip(a,b)), (name,a,b)
        for k in coords(a,b):
            assert k not in occupied,(name,k,occupied.get(k))
            occupied[k] = (key,name)
        groups.setdefault(key,[]).append((name,a,b))
    # Positive-area contacts only. Check both upgrade tracks independently, including
    # every intermediate installation, with the opposite rack empty or populated.
    def check_connected(solids):
        connected = {0}
        todo = [0]
        while todo:
            _,a,b = solids[todo.pop()]
            for j,(_,c,d) in enumerate(solids):
                if j not in connected:
                    shared = [min(e,g)-max(f,h) for f,e,h,g in zip(a,b,c,d)]
                    if min(shared)==0 and shared.count(0)==1:
                        connected.add(j)
                        todo.append(j)
        assert len(connected)==len(solids),[s for i,s in enumerate(solids) if i not in connected]
    for u,v in product(range(5),range(4)):
        included = [BASE]+['upgrade_'+str(i+1) for i in range(u)]+['analyzer_'+str(i+1) for i in range(v)]
        solids = [s for layer in included for s in groups[layer]]
        check_connected(solids)
    moving = groups[EMITTER]
    check_connected(moving)
    assert 0 < STROKE < 4
    for axis in (0,2):
        assert min(a[axis] for _,a,b in moving)+max(b[axis] for _,a,b in moving)==32
    # Extruding each cuboid downwards tests the entire continuous stroke, including
    # fractional offsets, against the union of the body and every optional layer.
    for name,(x,y,z),b in moving:
        assert y-STROKE>=3 and b[1]<=12
        for point in coords((x,y-STROKE,z),b):
            if point in occupied:
                assert occupied[point][0]==EMITTER,(name,point,occupied[point])
    assert [(a,b) for _,n,a,b,_ in parts if n=='Power socket']==[
        ((3,3,30),(13,13,32)), ((19,3,30),(29,13,32))]
    return occupied


def atlas(patches):
    # Largest first, never rotate. Split each free rectangle against the new patch.
    sheets, free, uv = {},{},{}
    for style,w,h in sorted(patches,key=lambda k:(-k[1]*k[2],-max(k[1:]),k)):
        if style=='lamp':
            for state in ('off','on'):
                img = Image.new("RGB",(16,16),tuple(PAL['1']))
                img.paste(surface('lamp_'+state,w,h),(0,0))
                sheets['lamp_'+state] = img
            uv[style,w,h] = ('lamp',[0,0,w,h])
            continue
        options = [( (r-l)*(b-t), key, l,t) for key,slots in free.items()
                   for l,t,r,b in slots if r-l>=w and b-t>=h]
        if options:
            _,key,x,y = min(options)
        else:
            key = 'plate_%02d'%len(free)
            free[key] = [(0,0,16,16)]
            sheets[key] = Image.new("RGB",(16,16),tuple(PAL['3']))
            x=y=0
        sheets[key].paste(surface(style,w,h),(x,y))
        uv[style,w,h] = (key,[x,y,x+w,y+h])
        spaces = set()
        for l,t,r,b in free[key]:
            if x>=r or x+w<=l or y>=b or y+h<=t:
                spaces.add((l,t,r,b))
            else:
                if x>l: spaces.add((l,t,x,b))
                if y>t: spaces.add((l,t,r,y))
                if x+w<r: spaces.add((x+w,t,r,b))
                if y+h<b: spaces.add((l,y+h,r,b))
        free[key] = [s for s in spaces if not any(
            l<=s[0] and t<=s[1] and r>=s[2] and b>=s[3] and (l,t,r,b)!=s
            for l,t,r,b in spaces)]
    return sheets,uv


def build():
    parts = assembly()
    occ = verify(parts)
    elements,patches,cells = {},set(),set()
    for group,name,a,b,paint in parts:
        faces = {}
        # Neither side of a sliding interface can occlude the other at bake time.
        hidden_by = (group,) if group==EMITTER else (BASE,group)
        for direction,(n,s,i,_,j,_) in AXES.items():
            outside = [q for q in wall(a,b,n,s) if occ.get(q,(None,))[0] not in hidden_by]
            if not outside:
                continue
            if group==BASE:
                for q in outside:
                    cells.add(tuple((v-s*(k==n))//16 for k,v in enumerate(q)))
            patch = (paint[direction],b[i]-a[i],b[j]-a[j])
            faces[direction] = patch
            patches.add(patch)
        assert faces,name
        elements.setdefault(group,[]).append({'name':name,'from':a,'to':b,'faces':faces})
    assert cells==set(product(range(2),repeat=3))
    sheets,uv = atlas(patches)
    def model(group):
        data = elements[group]
        textures = {'particle':BLOCK+'plate_00'}
        for el in data:
            for d,rect in el['faces'].items():
                key,area = uv[rect]
                textures[key] = BLOCK+('lamp_off' if key=='lamp' else key)
                el['faces'][d] = {'texture':'#'+key,'uv':area}
        return {'textures':textures,'elements':data}
    result = {'base':{'parent':'minecraft:block/block',**model(BASE)},
              'emitter':{'parent':'minecraft:block/block',**model(EMITTER)},
              'activeTextures':{'lamp':BLOCK+'lamp_on'},'layers':[]}
    for group in elements:
        if group in (BASE,EMITTER):
            continue
        family,number = group.split('_')
        prop,limit = ('level',4) if family=='upgrade' else ('analyzer',3)
        when = {prop:'|'.join(str(i) for i in range(int(number),limit+1))}
        result['layers'].append({'name':group,'when':when,'model':model(group)})
    return result,sheets


def check_export(model,images):
    known = set(PAL.values())
    for name,pic in images.items():
        assert pic.size==(16,16)
        assert all(bytes(color) in known for _,color in pic.convert('RGB').getcolors())
    assert images['lamp_off'].tobytes()!=images['lamp_on'].tobytes()
    assert model['activeTextures']=={'lamp':BLOCK+'lamp_on'}
    assert model['base']['textures']['lamp']==BLOCK+'lamp_off'
    references = set(model['activeTextures'].values())
    models = {BASE:model['base'],EMITTER:model['emitter']}
    for layer in model['layers']:
        models[layer['name']] = layer['model']
    assert len(model['layers'])==7 and len(models)==9
    for m in models.values():
        references.update(m['textures'].values())
        for e in m['elements']:
            for side,f in e['faces'].items():
                assert set(f)=={'texture','uv'} and f['texture'].startswith('#')
                path = m['textures'][f['texture'][1:]]
                assert path.startswith(BLOCK) and path[len(BLOCK):] in images
                _,_,i,_,j,_ = AXES[side]
                x,y,r,b = f['uv']
                assert 0<=x<r<=16 and 0<=y<b<=16
                assert (r-x,b-y)==tuple(e['to'][k]-e['from'][k] for k in (i,j))
    assert references=={BLOCK+key for key in images}
    verify([(group,e['name'],tuple(e['from']),tuple(e['to']),e['faces'])
            for group,m in models.items() for e in m['elements']])
    print('%d base + %d optional + %d emitter solids | 8 cells | 20 tier combinations | '
          '%d px stroke | %d tiles' % (len(model['base']['elements']),
          sum(len(i['model']['elements']) for i in model['layers']),
          len(model['emitter']['elements']),STROKE,len(images)))


def check_frozen(model,images):
    # Compare parsed data and pixel values, independent of JSON layout and PNG compression.
    frozen = json.loads((ROOT/'exploration_redesign.json').read_text(encoding='utf8'))
    assert frozen==json.loads(json.dumps(model)), 'Model differs from design.py'
    files = {path.stem[len(PREFIX):]:path for path in (ROOT/'textures').glob(PREFIX+'*.png')}
    assert files.keys()==images.keys(), files.keys() ^ images.keys()
    tiles = {}
    for key,path in files.items():
        with Image.open(path) as tile:
            assert tile.format=='PNG' and tile.mode=='RGBA' and tile.size==(16,16),path
            assert tile.tobytes()==images[key].convert('RGBA').tobytes(),path
            tiles[key] = tile.convert('RGB')
    check_export(frozen,tiles)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--board',action='store_true',help='Render a local proof sheet with NumPy')
    parser.add_argument('--check',action='store_true',help='Validate frozen files without writing assets')
    args = parser.parse_args()
    model,images = build()
    if not args.check:
        folder = ROOT/'textures'
        folder.mkdir(exist_ok=True)
        for name,im in images.items():
            im.convert('RGBA').save(folder/(PREFIX+name+'.png'))
        (ROOT/'exploration_redesign.json').write_text(json.dumps(model,indent=2)+'\n',encoding='utf8')
    check_frozen(model,images)
    if args.board:
        board(model,images)



def board(model,images):
    """Orthographic proof rendered directly from the exported UVs, without game assets."""
    import numpy as np
    from PIL import ImageDraw, ImageFont
    from math import radians,cos,sin
    canvas = Image.new("RGB",(1500,1490),'#e2e4df')
    draw = ImageDraw.Draw(canvas)
    def font(n,bold=False):
        for face in (('segoeuib.ttf' if bold else 'segoeui.ttf'),'DejaVuSans.ttf'):
            try:
                return ImageFont.truetype(face,n)
            except OSError:
                pass
        return ImageFont.load_default(size=n)

    def label(x,y,s,n,color='#24313a',bold=False):
        draw.text((x,y),s,font=font(n,bold),fill=color)
    draw.rectangle((0,0,1500,95),fill='#19232c')
    draw.rectangle((38,27,46,68),fill='#e4b858')
    label(64,20,'ASTRA    /    Precision seismic station',35,'#f2f1e6',True)
    label(1138,34,'ORES AND DRILLS     /     2 x 2 x 2',19,'#b2c2bf',True)
    def render(cx,cy,scale,yaw,tilt,on=False,full=False,isolated=False):
        theta,phi = radians(yaw),radians(tilt)
        eye = np.array([sin(theta)*cos(phi),sin(phi),-cos(theta)*cos(phi)])
        right = np.array([-cos(theta),0,-sin(theta)])
        down = np.cross(right,eye)
        origin = np.array([16.,9. if isolated else 16.,16.])
        size = int(scale*(30 if isolated else 58))
        buf = np.full((size,size),-1000.)
        rgb = np.zeros((size,size,4),dtype=np.uint8)
        offset = STROKE if on else 0
        shoe = dict(model['emitter'])
        shoe['elements'] = [{**e, **{k:[x,y-offset,z] for k in ('from','to')
                              for x,y,z in [e[k]]}} for e in shoe['elements']]
        models = [shoe] if isolated else [model['base'],shoe]
        if full:
            models.extend(layer['model'] for layer in model['layers'])
        occ = np.zeros((36,36,36),dtype=np.uint8)
        for m in models:
            for e in m['elements']:
                occ[tuple(slice(i+2,j+2) for i,j in zip(e['from'],e['to']))]=1
        for m in models:
            tex = m['textures'].copy()
            if on:
                tex.update(model['activeTextures'])
            for e in m['elements']:
                a,b = np.array(e['from']),np.array(e['to'])
                for side,face in e['faces'].items():
                    n,s,i,u,j,v = AXES[side]
                    if s*eye[n]<1e-5:
                        continue
                    plane = b[n] if s>0 else a[n]
                    corners = np.array(list(product(*[(plane,) if k==n else (a[k],b[k]) for k in range(3)])))
                    proj = (corners-origin) @ np.stack((right,down)).T * scale+size/2
                    left,top = np.floor(proj.min(0)).astype(int)
                    r,bot = np.ceil(proj.max(0)).astype(int)
                    Y,X = np.mgrid[top:bot,left:r]
                    ref = origin+((X[...,None]+.5-size/2)*right+(Y[...,None]+.5-size/2)*down)/scale
                    distance = (plane-ref[...,n])/eye[n]
                    px = ref+eye*distance[...,None]
                    valid = ((px[...,i]>=a[i])&(px[...,i]<b[i])&(px[...,j]>=a[j])&
                             (px[...,j]<b[j])&(distance>buf[Y,X]))
                    if not valid.any():
                        continue
                    x,y = X[valid],Y[valid]
                    pos = px[valid]
                    buf[y,x] = distance[valid]
                    st = np.floor(pos).astype(int)
                    st[:,n] = plane if s>0 else plane-1
                    uv = face['uv']
                    U = uv[0]+(st[:,i]-a[i] if u==1 else b[i]-1-st[:,i])
                    V = uv[1]+(st[:,j]-a[j] if v==1 else b[j]-1-st[:,j])
                    name = tex[face['texture'][1:]][len(BLOCK):]
                    pixels = np.asarray(images[name])[V,U].astype(float)
                    # Local contact shadows from neighbouring opaque voxels.
                    light = {'up':1.10,'north':.99,'south':.95,'east':.81,'west':.84,'down':.61}[side]
                    shade = np.full(len(x),light)
                    for axis in (i,j):
                        for step in (1,-1):
                            offset = st+2
                            offset[:,axis] += step
                            shade -= .10*occ[tuple(offset.T)]
                    if name=='lamp_on':
                        shade[:] = 1.07
                    rgb[y,x,:3] = np.clip(pixels*shade[:,None],0,255)
                    rgb[y,x,3] = 255
        pic = Image.fromarray(rgb)
        pic = pic.crop(pic.getbbox())
        canvas.paste(pic,(cx-pic.width//2,cy-pic.height//2),pic)
    for idx,(title,angle,elev,on,full) in enumerate([
        ('01    /    Signal console',19,15,False,False),
        ('02    /    Working',0,0,True,False),
        ('03    /    Twin power feeds',180,0,False,False),
        ('04    /    Scanner IV',71,16,True,True),
        ('05    /    Analyzer III',-61,18,True,True),
        ('06    /    Survey datum and bus',-151,39,False,True)]):
        cx,cy = 250+500*(idx%3), 331+485*(idx//3)
        label(cx-210,cy+207,title,21,bold=True)
        render(cx,cy,10 if not elev else (8 if full else 9),angle,elev,on,full)
    draw.line((40,1055,1460,1055),fill='#b5bfbe',width=2)
    for idx,(title,angle,elev) in enumerate([
        ('07    /    Moving bellows',27,28),
        ('08    /    Flat wear surface',-24,-36),
        ('09    /    Extended shoe',27,-16)]):
        cx = 250+500*idx
        label(cx-210,1410,title,21,bold=True)
        render(cx,1230,16 if idx<2 else 8,angle,elev,on=idx==2,isolated=idx<2)
    canvas.save(ROOT/'proof.webp',lossless=True)


if __name__=='__main__':
    main()
