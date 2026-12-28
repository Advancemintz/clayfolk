# Draws the skins, models and texts of the clay people. Needs Pillow. Run from any folder.
"""Draws the soldiers' skins and writes their hand-held models."""
import json, random, sys
from PIL import Image
import os; R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../src/main/resources/assets/clayfolk/')
def hx(c): return ((c>>16)&255,(c>>8)&255,c&255)
def sh(c,f): return tuple(max(0,min(255,int(v*f))) for v in c)
# box unwrap: name -> (u,v,w,h,d)
B={'head':(0,0,8,8,8),'hat':(32,0,8,8,8),'body':(16,16,8,12,4),'arm':(40,16,4,12,4),'leg':(0,16,4,12,4)}
def faces(n):
    u,v,w,h,d=B[n]
    return {'top':(u+d,v,w,d),'bottom':(u+d+w,v,w,d),'right':(u,v+d,d,h),'front':(u+d,v+d,w,h),'left':(u+d+w,v+d,d,h),'back':(u+2*d+w,v+d,w,h)}
LOOK={ # clay, cloth, trim
 'brick':(0xB9614A,0x7E3527,0xD9CDBF),'terracotta':(0xD58A5B,0xE0B050,0x3E8E8A),
 'mud':(0x8A6B50,0x55663A,0x3D2E22),'porcelain':(0xEEF1F4,0x3E66A8,0xD8B24A),'stray':(0xA4ACBA,0xA4ACBA,0x8C94A3)}
for name,(clay,cloth,trim) in LOOK.items():
    rnd=random.Random(name); clay,cloth,trim=map(hx,(clay,cloth,trim))
    im=Image.new('RGBA',(64,64)); px=im.load()
    def paint(part,face,fn):
        x0,y0,w,h=faces(part)[face]
        for y in range(h):
            for x in range(w):
                c=fn(x,y,w,h)
                if c: px[x0+x,y0+y]=c+(255,)
    def skin(x,y,w,h): return sh(clay,rnd.uniform(.93,1.05)*(1.04-.12*y/h))
    for p in ('head','body','arm','leg'):
        for f in faces(p): paint(p,f,skin)
    # face: two big dark eyes with a glint, and a small mouth
    x0,y0,_,_=faces('head')['front']
    dark=(38,30,34) if name!='porcelain' else (30,48,92)
    for ex in(1,5):
        for dx in(0,1):
            for dy in(3,4): px[x0+ex+dx,y0+dy]=dark+(255,)
        px[x0+ex+(0 if ex==1 else 1),y0+3]=(250,250,250,255)
    px[x0+3,y0+6]=px[x0+4,y0+6]=sh(clay,.62)+(255,)
    if name=='stray':
        for _ in range(26):  # thumb marks
            f=rnd.choice(['front','back','left','right']); p=rnd.choice(['body','arm','leg'])
            a,b,w,h=faces(p)[f]; px[a+rnd.randrange(w),b+rnd.randrange(h)]=sh(clay,.8)+(255,)
    else:
        def tunic(x,y,w,h):
            if y==7: return sh(trim,1)
            if y<10:
                if name=='brick': return sh(cloth,.75) if y%3==2 or (x+(y//3)*2)%4==3 else sh(cloth,rnd.uniform(1.0,1.2))
                if name=='terracotta': return trim if y in(2,4) and (x+y//2)%2 else sh(cloth,rnd.uniform(.94,1.05))
                if name=='mud': return sh(cloth,rnd.uniform(.7,1.15)) if y<8 or rnd.random()<.6 else None
                if name=='porcelain': return cloth if (abs(x%4-1.5)+abs(y%4-1.5))<1.6 else sh(clay,1.03)
        for f in('front','back','left','right'): paint('body',f,tunic)
        paint('body','top',lambda x,y,w,h:cloth)
        for f in('front','back','left','right'):
            paint('arm',f,lambda x,y,w,h:sh(cloth,1.05) if y<3 else trim if y==3 else None)
            paint('leg',f,lambda x,y,w,h:sh(cloth,.7) if y>9 else None)
        paint('leg','bottom',lambda x,y,w,h:sh(cloth,.6))
        # headgear on the hat layer
        if name=='brick':
            for f in('front','back','left','right'): paint('hat',f,lambda x,y,w,h:sh(cloth,.8) if y==2 else sh(cloth,1.15) if y<2 else None)
            paint('hat','top',lambda x,y,w,h:sh(cloth,1.25 if (x+y)%4 else .85))
        if name=='terracotta':
            for f in('front','back','left','right'): paint('hat',f,lambda x,y,w,h:(trim if x%2 else cloth) if y==1 else None)
            paint('hat','back',lambda x,y,w,h:cloth if y in(2,3,4,5) and x in(3,4) else (trim if x%2 else cloth) if y==1 else None)
        if name=='mud':
            for f in('front','back','left','right'): paint('hat',f,lambda x,y,w,h:sh(cloth,rnd.uniform(.8,1.3)) if y<rnd.choice([1,2,3]) else None)
            paint('hat','top',lambda x,y,w,h:sh(cloth,rnd.uniform(.8,1.4)))
        if name=='porcelain':
            for f in('front','back','left','right'): paint('hat',f,lambda x,y,w,h:trim if y==2 else cloth if y==1 and x%2 else None)
    im.save(R+f'textures/entity/soldier/{name}.png'); im.save(R+f'textures/item/soldier_{name}.png')
# clay giants: rougher clay, painted bands, and cracks that spread in three steps
os.makedirs(R+'textures/entity/golem',exist_ok=True)
for name,(clay,cloth,trim) in LOOK.items():
    if name=='stray': continue
    rnd=random.Random(name+' golem'); clay,cloth,trim=map(hx,(clay,cloth,trim))
    im=Image.new('RGBA',(64,64)); px=im.load()
    for p in ('head','body','arm','leg'):
        for f,(x0,y0,w,h) in faces(p).items():
            for y in range(h):
                for x in range(w):
                    c=sh(clay,rnd.uniform(.82,1.04)*(1.02-.16*y/h))
                    if f not in('top','bottom'):
                        if p=='body' and y in(4,7): c=sh(trim,rnd.uniform(.9,1.05))
                        if p=='body' and y in(5,6): c=trim if (x+y)%3==0 else sh(cloth,rnd.uniform(.9,1.05))
                        if p=='arm' and y in(3,8): c=sh(cloth,rnd.uniform(.9,1.05))
                        if p=='arm' and y>9 or p=='leg' and y>9: c=sh(clay,rnd.uniform(.6,.75))
                    px[x0+x,y0+y]=c+(255,)
    x0,y0,_,_=faces('head')['front']
    for x in range(1,7): px[x0+x,y0+2]=sh(clay,.6)+(255,) # heavy brow
    for ex in(1,2,5,6): px[x0+ex,y0+3]=(255,214,110,255); px[x0+ex,y0+4]=(226,140,52,255)
    for x in(2,3,4,5): px[x0+x,y0+6]=sh(clay,.5)+(255,)
    for level in range(3):
        if level:
            for p,n in(('head',2),('body',4),('arm',3),('leg',2)):
                for f in('front','back','left','right'):
                    a,b,w,h=faces(p)[f]
                    for _ in range(n*level//2+(rnd.random()<.5)):
                        x,y=rnd.randrange(w),rnd.randrange(h)
                        for _ in range(3+3*level):
                            px[a+x,b+y]=sh(clay,.34)+(255,)
                            if rnd.random()<.65: y=min(h-1,y+1)
                            else: x=max(0,min(w-1,x+rnd.choice((-1,1))))
        im.save(R+f'textures/entity/golem/{name}_{level}.png')
# the figure held in the hand, using the same skins. 1 skin pixel = 0.4 of a model unit
U=0.4
def el(part,x,y,z,grow=0,scale=1):
    _,_,w,h,d=B[part]; s=U*scale
    fr=[8+x*U-grow, y*U-grow, 8+z*U-grow]; to=[fr[0]+w*s+2*grow, fr[1]+h*s+2*grow, fr[2]+d*s+2*grow]
    m={'up':'top','down':'bottom','west':'right','south':'front','east':'left','north':'back'}; f={}
    for mc,k in m.items():
        a,b,fw,fh=faces(part)[k]; f[mc]={'uv':[a/4,b/4,(a+fw)/4,(b+fh)/4],'texture':'#skin'}
    return {'from':[round(v,3) for v in fr],'to':[round(v,3) for v in to],'faces':f}
els=[el('leg',-4,0,-2),el('leg',0,0,-2),el('body',-4,12,-2),el('arm',-8,12,-2),el('arm',4,12,-2),el('head',-5.2,24,-5.2,0,1.3),el('hat',-5.2,24,-5.2,.2,1.3)]
disp={'gui':{'rotation':[20,-30,0],'translation':[0,-1,0],'scale':[1.05]*3},'ground':{'translation':[0,2,0],'scale':[.55]*3},
 'fixed':{'rotation':[0,180,0],'translation':[0,0,0],'scale':[1]*3},'head':{'translation':[0,14,0],'scale':[1]*3},
 'thirdperson_righthand':{'rotation':[70,0,0],'translation':[0,2,1],'scale':[.55]*3},'thirdperson_lefthand':{'rotation':[70,0,0],'translation':[0,2,1],'scale':[.55]*3},
 'firstperson_righthand':{'rotation':[0,150,0],'translation':[0,3,0],'scale':[.62]*3},'firstperson_lefthand':{'rotation':[0,-150,0],'translation':[0,3,0],'scale':[.62]*3}}
def w(p,o): open(R+p,'w').write(json.dumps(o,indent='\t')+'\n')
w('models/item/companion.json',{'gui_light':'front','textures':{'particle':'#skin'},'elements':els,'display':disp})
for n in LOOK: w(f'models/item/companion_{n}.json',{'parent':'clayfolk:item/companion','textures':{'skin':f'clayfolk:item/soldier_{n}'}})
mod=lambda m:{'type':'minecraft:model','model':'clayfolk:item/'+m}
w('items/companion.json',{'model':{'type':'minecraft:select','property':'minecraft:custom_model_data','index':0,'cases':[{'when':n,'model':mod('companion_'+n)} for n in LOOK if n!='stray'],'fallback':mod('companion_stray')}})
w('items/leaf_hat.json',{'model':mod('leaf_hat')})
def box(a,b,t,**k):
    return {'from':a,'to':b,'faces':{f:{'texture':'#'+t,'uv':[0,0,8,8] if t in('leaf','stem') else [4,4,12,12]} for f in('up','down','north','south','east','west')},**k}
w('models/item/leaf_hat.json',{'textures':{'leaf':'minecraft:block/azalea_leaves','stem':'minecraft:block/oak_log','particle':'minecraft:block/azalea_leaves'},
 'elements':[box([0,17,0],[16,18,16],'leaf'),box([3,18,3],[13,19,13],'leaf'),box([7,14,7],[9,17,9],'stem')],'display':{'head':{'scale':[1.6]*3,'translation':[0,3,0]},'gui':{'rotation':[30,45,0],'translation':[0,-5,0],'scale':[.6]*3}}})
# their tools. Pots are carried on the head, empty or heaped with clay
def pot(full,of='yellow_terracotta',rim='white_terracotta'):
    e=[box([3,0,3],[13,2,13],'pot'),box([2,2,2],[4,9,14],'pot'),box([12,2,2],[14,9,14],'pot'),box([4,2,2],[12,9,4],'pot'),box([4,2,12],[12,9,14],'pot'),
       box([1,8,1],[15,10,3],'rim'),box([1,8,13],[15,10,15],'rim'),box([1,8,3],[3,10,13],'rim'),box([13,8,3],[15,10,13],'rim')]
    if full: e+=[box([4,2,4],[12,10,12],'clay'),box([5.5,10,5],[11,12.5,10.5],'clay')]
    return {'textures':{'pot':'minecraft:block/'+of,'rim':'minecraft:block/'+rim,'clay':'minecraft:block/clay','particle':'minecraft:block/'+of},'elements':e,
     'display':{'head':{'scale':[1.2]*3,'translation':[0,14,0]},'gui':{'rotation':[30,45,0],'translation':[0,2.5,0],'scale':[.7]*3},'ground':{'translation':[0,3,0],'scale':[.4]*3},'fixed':{'scale':[.8]*3},
      **{h+'person_'+s+'hand':{'rotation':[0,45,0],'translation':[0,3,0],'scale':[.4]*3} for h in('first','third') for s in('right','left')}}}
for n,f,*of in(('clay_pot',False),('clay_pot_full',True),*[(f'tiny_{m}_pot'+x,bool(x),b,c) for m,b,c in(('copper','copper_block','cut_copper'),('iron','iron_block','smooth_stone')) for x in('','_full')]): w(f'models/item/{n}.json',pot(f,*of)); w(f'items/{n}.json',{'model':mod(n)})
TOOL={'clay_shovel':["............aaa.","...........aabba","...........abbca","..........aabbca","..........dabca.",".........de.aa..","........de......",".......de.......","......de........",".....de.........","....de..........","...de...........","..de............",".de............."],
 'clay_trowel':["................","..........aaaa..","........aabbba..","......aabbbba...",".....abbbbca....",".....abbbca.....",".....abbca......",".....abca.......","....daaa........","...de...........","..de............",".de............."]}
CLAY=((128,92,48),(214,172,104),(240,208,146))
METAL={'flint':((34,34,38),(74,74,80),(118,118,126)),'copper':((132,62,38),(214,112,78),(246,166,130)),'iron':((92,92,96),(196,196,200),(240,240,244))}
PICK=["....aaaaa.......","...abbbbbaa.....","....aaaabbba....","........adbba...",".......de.abba..","......de...aba..",".....de....aba..","....de.....aba..","...de.......a...","..de............",".de............."]
ALLTOOLS=[(n,rows,CLAY) for n,rows in TOOL.items()]+[(f'tiny_{m}_{k}',r,c) for m,c in METAL.items() for k,r in(('shovel',TOOL['clay_shovel']),('trowel',TOOL['clay_trowel']),('pick',PICK))]
for n,rows,(A,B_,C) in ALLTOOLS:
    im=Image.new('RGBA',(16,16)); px=im.load(); pal={'a':A,'b':B_,'c':C,'d':(104,78,45),'e':(140,108,66)}
    for y,r in enumerate(rows):
        for x,c in enumerate(r):
            if c in pal: px[x,y+1]=pal[c]+(255,)
    im.save(R+f'textures/item/{n}.png')
    w(f'models/item/{n}.json',{'parent':'minecraft:item/handheld','textures':{'layer0':'clayfolk:item/'+n}}); w(f'items/{n}.json',{'model':mod(n)})
# hearth: ring of stones, crossed sticks, embers
st=[box([3+dx,0,3+dz],[5.5+dx,2+(dx*7+dz*3)%3*.5,5.5+dz],'stone') for dx,dz in[(0,1),(0,4),(0,6.5),(7.5,1),(7.5,4),(7.5,6.5),(2.5,0),(5,0),(2.5,7.5),(5,7.5)]]
st+=[box([5,0,7],[11,1.4,8.4],'log'),box([7.2,.8,5],[8.6,2.2,11],'log'),box([5.6,0,5.6],[10.4,.5,10.4],'ember')]
fire=[{'from':[5.5,1,8],'to':[10.5,6,8],'shade':False,'light_emission':15,'rotation':{'origin':[8,3,8],'axis':'y','angle':a},'faces':{f:{'uv':[0,0,16,16],'texture':'#fire'} for f in('north','south')}} for a in(45,-45)]
w('models/block/hearth.json',{'ambientocclusion':False,'textures':{'stone':'minecraft:block/cobblestone','log':'minecraft:block/oak_log','ember':'minecraft:block/magma','fire':'minecraft:block/campfire_fire','particle':'minecraft:block/cobblestone'},'elements':st+fire})
w('models/block/trade_mat.json',{'textures':{'mat':'clayfolk:block/trade_mat','particle':'clayfolk:block/trade_mat'},'elements':[{'from':[1,0,3],'to':[15,.6,13],'faces':{f:{'texture':'#mat','uv':[1,3,15,13] if f in('up','down') else [1,3,15,4]} for f in('up','down','north','south','east','west')}}]})
for n in('hearth','trade_mat'): w(f'blockstates/{n}.json',{'variants':{'':{'model':'clayfolk:block/'+n}}})
im=Image.new('RGBA',(16,16)); px=im.load(); rnd=random.Random(4)
for y in range(16):
    for x in range(16):
        c=(214,188,140) if (x+y)%2 else (201,173,124)
        if x in(1,14) or y in(3,12): c=(168,72,52)
        if x in(7,8): c=(92,120,116)
        if 3<=x<=5 and y in(5,10) or 10<=x<=12 and y in(5,10) or x in(3,5,10,12) and 5<y<10 and False: c=(150,120,84)
        px[x,y]=sh(c,rnd.uniform(.95,1.05))+(255,)
im.save(R+'textures/block/trade_mat.png')
# The altar, and what is made there.
def cube(a,b,**t):
    """A box with a texture for each side, or 'all' for the rest."""
    uv={'up':(a[0],a[2],b[0],b[2]),'down':(a[0],a[2],b[0],b[2]),'north':(a[0],16-b[1],b[0],16-a[1]),'south':(a[0],16-b[1],b[0],16-a[1]),'east':(a[2],16-b[1],b[2],16-a[1]),'west':(a[2],16-b[1],b[2],16-a[1])}
    return {'from':list(a),'to':list(b),'faces':{s:{'texture':'#'+t.get(s,t['all']),'uv':list(v)} for s,v in uv.items()}}
w('models/block/altar.json',{'textures':{'stone':'minecraft:block/polished_andesite','clay':'minecraft:block/clay','trim':'minecraft:block/terracotta','particle':'minecraft:block/polished_andesite'},'elements':[
    cube((2,0,2),(14,3,14),all='stone'),cube((4,3,4),(12,10,12),all='trim'),cube((1,10,1),(15,13,15),all='stone'),cube((3,13,3),(13,13.6,13),all='clay')]
    +[cube((x,13,z),(x+2,14.5,z+2),all='trim') for x in(1,13) for z in(1,13)]})
w('models/block/listening_ear.json',{'textures':{'back':'minecraft:block/clay','ear':'minecraft:block/terracotta','deep':'minecraft:block/brown_terracotta','particle':'minecraft:block/clay'},
    'display':{'gui':{'rotation':[0,0,0],'translation':[0,0,0],'scale':[1.1,1.1,1.1]},'fixed':{'rotation':[0,180,0],'translation':[0,0,0],'scale':[1,1,1]}},'elements':[
    cube((4,2,15),(12,14,16),all='back'),cube((5,3,13),(11,13,15),all='ear'),cube((6.5,5,12.9),(10,11.5,13),all='deep'),
    cube((5,11,12),(11,13.4,13),all='ear'),cube((4.6,5,12),(6.4,11,13),all='ear'),cube((5.6,3,12),(9,5,13),all='ear')]})
w('models/block/waking_lump.json',{'textures':{'clay':'minecraft:block/clay','eye':'minecraft:block/magenta_concrete','gem':'minecraft:block/amethyst_block','particle':'minecraft:block/clay'},'elements':[
    cube((3,0,3),(13,7,13),all='clay'),cube((4,7,4),(12,9,12),all='clay'),cube((5,3.5,2.7),(6.6,5.4,3),all='eye'),cube((9.4,3.5,2.7),(11,5.4,3),all='eye'),
    cube((4,0,1.5),(6.5,1.5,3),all='clay'),cube((9.5,0,1.5),(12,1.5,3),all='clay'),cube((6,9,8),(7.5,12,9.5),all='gem'),cube((8,9,7),(9.2,11,8.2),all='gem')]})
w('blockstates/altar.json',{'variants':{'':{'model':'clayfolk:block/altar'}}})
w('blockstates/waking_lump.json',{'variants':{'':{'model':'clayfolk:block/waking_lump'}}})
w('blockstates/listening_ear.json',{'variants':{'facing='+d:{'model':'clayfolk:block/listening_ear',**({'y':y} if y else {})} for d,y in(('north',0),('east',90),('south',180),('west',270))}})
for n in('listening_ear','waking_lump'):
    m=json.load(open(R+f'models/block/{n}.json'))
    w(f'models/item/{n}.json',{'parent':'minecraft:block/block' if n=='waking_lump' else f'clayfolk:block/{n}',**({} if n!='waking_lump' else {'textures':m['textures'],'elements':m['elements']})})
    w(f'items/{n}.json',{'model':{'type':'minecraft:model','model':f'clayfolk:item/{n}'}})
def draw(name,rows,colors):
    im=Image.new('RGBA',(16,16)); rnd=random.Random(name)
    for y,row in enumerate(rows):
        for x,c in enumerate(row):
            if c in colors: im.putpixel((x,y),sh(hx(colors[c]),rnd.uniform(.95,1.05))+(255,))
    im.save(R+f'textures/item/{name}.png')
    w(f'models/item/{name}.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'clayfolk:item/{name}'}})
    w(f'items/{name}.json',{'model':{'type':'minecraft:model','model':f'clayfolk:item/{name}'}})
# A pat of clay with a fist pressed into it, with flecks of gold.
draw('champion_clay',['                ','                ','     oooooo     ','   oollllllmo   ','  ollllllllmmo  ','  ollodododlmo  ',' olllodododlmmo ',' ollloooooolgmo ',' oglldddddolmmo ',' ollldddddolmmo ',' olllodddoolgmo ','  olgloooolmmo  ','  olllllllmmmo  ','   oommgmmmoo   ','     oooooo     ','                '],
    {'o':0x6E7684,'l':0xB4BCCB,'m':0x98A1B1,'d':0x7F8899,'g':0xF0C040})
# A slab with lines of writing.
draw('memory_tablet',['                ','   oooooooooo   ','  ollllllllllo  ','  olddlddddlmo  ','  ollllllllmmo  ','  oldddlddlmmo  ','  ollllllllmmo  ','  olddddlddlmo  ','  ollllllllmmo  ','  oldlddddlmmo  ','  ollllllllmmo  ','  olddddlllmmo  ','  ollllllmmmmo  ','  ommmmmmmmmmo  ','   oooooooooo   ','                '],
    {'o':0x6B4636,'l':0xC98A62,'m':0xB27550,'d':0x5A372A})
L=json.load(open(R+'lang/en_us.json'))
L.update({"block.clayfolk.altar":"Clay Altar","block.clayfolk.listening_ear":"Listening Ear","block.clayfolk.waking_lump":"Waking Lump","item.clayfolk.champion_clay":"Champion's Clay","item.clayfolk.memory_tablet":"Memory Tablet",
"message.clayfolk.altar.cold":"The altar is cold. The wonder beside it is broken, or nobody is home","message.clayfolk.altar.stranger":"%s does not trust you near its altar","message.clayfolk.altar.taken":"Someone else has something on this altar",
"message.clayfolk.altar.wait":"%s: %s minutes to go","message.clayfolk.altar.begun":"%s: come back in 20 minutes","message.clayfolk.altar.needs":"%s: needs %s %s and %s %s","message.clayfolk.crafted":"%s has made something at its altar: %s","message.clayfolk.looted":"%s has robbed %s of this: %s",
"message.clayfolk.ear":"The ear hears a %s  %s  %s blocks","message.clayfolk.champion":"%s is a champion now","tooltip.clayfolk.champion":"A champion","tooltip.clayfolk.champion_clay":"Hold a companion in the other hand and use it",
"tooltip.clayfolk.tablet":"Carry it, and it keeps what you know if you fall","tooltip.clayfolk.tablet.full":"%s points of experience. Read it to learn them again","screen.clayfolk.altar.has":"From the altar: %s","screen.clayfolk.altar.making":"On the altar: %s, %s%%"})
L.update({f'item.clayfolk.tiny_{m}_{k}':f'Tiny {m.title()} {k.title()}' for m in METAL for k in('shovel','pot','trowel','pick') if (m,k)!=('flint','pot')})
L.update({"message.clayfolk.woke":"In %s a lump of clay has opened its eyes","message.clayfolk.slept":"The waking clay of %s has gone back to sleep"})
L.update({"message.clayfolk.struck":"%s has struck %s in its mine","ore.clayfolk.flint":"flint","ore.clayfolk.copper":"copper","ore.clayfolk.iron":"iron"})
L.update({
"wonder.clayfolk.bell":"Great Bell","wonder.clayfolk.lighthouse":"Lighthouse","wonder.clayfolk.colosseum":"Colosseum","wonder.clayfolk.library":"Library","message.clayfolk.wonder.begun":"%s has begun to build a %s","message.clayfolk.wonder.done":"%s has finished its %s","screen.clayfolk.wonder.part":"%s: %s%%","screen.clayfolk.wonders":"%s wonders","screen.clayfolk.wonders.and":"%s wonders, %s","screen.clayfolk.wonder.rare.bell":"Copper: %s/%s","screen.clayfolk.wonder.rare.lighthouse":"Glowstone: %s/%s","screen.clayfolk.wonder.rare.colosseum":"Gold: %s/%s","screen.clayfolk.wonder.rare.library":"Books: %s/%s","chronicle.clayfolk.title":"The Chronicle of %s\n\nWritten down by those who were there, and by some who only heard of it.","chronicle.clayfolk.day":"Day %s","chronicle.clayfolk.nothing":"Nothing has happened yet that anyone wrote down.","chronicle.clayfolk.stage.3":"%s became a town.","chronicle.clayfolk.stage.4":"%s became a city.","chronicle.clayfolk.great":"%s became a great city.","chronicle.clayfolk.wonder.bell":"%s hung its Great Bell.","chronicle.clayfolk.wonder.lighthouse":"%s lit its Lighthouse.","chronicle.clayfolk.wonder.colosseum":"%s opened its Colosseum.","chronicle.clayfolk.wonder.library":"%s opened its Library.","chronicle.clayfolk.shaping":"%s began to shape a clay person as tall as the giants.","chronicle.clayfolk.avatar_fell":"The avatar of %s fell.","chronicle.clayfolk.betrayed":"%s attacked %s, though there was peace.","chronicle.clayfolk.truce":"%s and %s made peace.","chronicle.clayfolk.raid.won":"%s was beaten by raiders from %s.","chronicle.clayfolk.raid.held":"%s held out against raiders from %s.",
"entity.clayfolk.brute":"Clay Brute","entity.clayfolk.golem":"Clay Golem","entity.clayfolk.avatar":"Clay Avatar","message.clayfolk.shaping":"%s has begun to shape a clay person as tall as you","message.clayfolk.shaping.like":"%s has begun to shape a giant of clay. It looks a lot like %s","message.clayfolk.avatar_fell":"The avatar of %s has fallen","message.clayfolk.hunted":"The avatar of %s is coming for you","message.clayfolk.present":"The avatar of %s has something for you","screen.clayfolk.avatar":"Their avatar stands","screen.clayfolk.avatar.shaping":"Avatar: %s%% done","screen.clayfolk.avatar.gems":"Avatar: %s/%s diamonds","message.clayfolk.golem":"%s has raised a %s","screen.clayfolk.golems":"Giants: %s brutes, %s golems",
"wall.clayfolk.1":"stick fence","wall.clayfolk.2":"wall of earth and logs","wall.clayfolk.3":"stone wall","wall.clayfolk.4":"great wall","message.clayfolk.wall":"%s has finished its %s","screen.clayfolk.wall":"Around it: a %s","screen.clayfolk.wall.part":"Around it: a %s (%s%%)",
"block.clayfolk.hearth":"Tiny Hearth","block.clayfolk.trade_mat":"Trade Mat","item.clayfolk.companion":"Clay Companion","item.clayfolk.leaf_hat":"Leaf Hat",
"entity.clayfolk.soldier":"Clay Soldier","entity.clayfolk.thrown_soldier":"Thrown Clay Soldier","entity.clayfolk.tiny_arrow":"Tiny Arrow",
"tooltip.clayfolk.stray":"Belongs to nobody but you","tooltip.clayfolk.from":"From %s","tooltip.clayfolk.hurt":"Knocked out. Hold a clay ball in your other hand to mend",
"message.clayfolk.offer":"They offer %s %s for %s %s","message.clayfolk.knocked_out":"%s is out cold and needs a clay ball","message.clayfolk.behind":"%s tugs your sleeve: %s behind you!",
"message.clayfolk.clay":"%s points %s  Clay, %s blocks","message.clayfolk.horn":"A tiny horn sounds. They have seen you","message.clayfolk.hide":"They scatter and hide. Crouch to look harmless","message.clayfolk.crowded":"Another camp is too near for them to start their own","tooltip.clayfolk.free":"Crouch and use on the ground to set down. Four together start a camp","message.clayfolk.cold":"Nobody is home",
"message.clayfolk.runner":"%s has sent a runner to %s","message.clayfolk.letter.given":"%s trusts you with a letter to %s","message.clayfolk.letter.way":"To %s  %s  %s blocks","message.clayfolk.letter.sealed":"It is sealed, and meant for %s. Crouch to open it anyway","message.clayfolk.letter.wrong":"This letter is for %s","message.clayfolk.letter.back":"%s has taken its letter back","message.clayfolk.letter.read":"%s has got a letter from %s","message.clayfolk.letter.yours":"%s is glad of the letter you brought from %s","message.clayfolk.letter.nosy":"%s sees that someone has opened the letter from %s","message.clayfolk.letter.old":"Nobody in %s was waiting for this letter any more","message.clayfolk.letter.lost":"%s has given up on the letter it gave you","message.clayfolk.gear.lent":"%s will put your %s to good use","message.clayfolk.gear.full":"%s has one of these already","message.clayfolk.gear.back":"You have your %s back","message.clayfolk.gear.busy":"They are out with your %s. Ask again later","message.clayfolk.gear.worn":"%s has worn out your %s","message.clayfolk.fire.out":"%s has put out a fire","item.clayfolk.letter":"Letter","item.clayfolk.clay_shovel":"Tiny Shovel","item.clayfolk.clay_pot":"Tiny Pot","item.clayfolk.clay_trowel":"Tiny Trowel","tooltip.clayfolk.letter.from":"From %s","tooltip.clayfolk.letter.to":"To %s","tooltip.clayfolk.letter.sealed":"Sealed","tooltip.clayfolk.letter.opened":"The seal is broken",
"message.clayfolk.caravan":"%s has sent a caravan to %s with %s","message.clayfolk.traded":"The caravan of %s is back from %s with %s","message.clayfolk.robbed":"A caravan from %s has been robbed by %s","message.clayfolk.held_off":"A caravan from %s has beaten off robbers from %s","good.clayfolk.clay":"%s clay","good.clayfolk.stone":"%s stone","good.clayfolk.wood":"%s wood","good.clayfolk.gunpowder":"%s gunpowder","good.clayfolk.glowstone":"%s glowstone","good.clayfolk.books":"%s books","good.clayfolk.gold":"%s gold","good.clayfolk.copper":"%s copper",
"message.clayfolk.preparing":"%s is piling up weapons","message.clayfolk.called_off":"%s has put its weapons away","message.clayfolk.demand.deposit":"An army from %s is outside %s and wants its clay","message.clayfolk.demand.rule":"An army from %s is outside %s and wants to rule it","message.clayfolk.demand.destroy":"An army from %s has come to tear down %s","message.clayfolk.withdrew":"The army from %s has left %s without a fight","message.clayfolk.yielded":"%s has given in to %s","message.clayfolk.raid_yielded":"%s has laid down its arms","message.clayfolk.bowed":"%s now answers to %s","message.clayfolk.tribute":"%s has received %s clay from %s","message.clayfolk.destroyed":"Soldiers from %s have torn down %s","message.clayfolk.stand":"You stand with %s. The army outside has seen you","screen.clayfolk.demand.deposit":"%s is outside and wants our clay","screen.clayfolk.demand.rule":"%s is outside and wants to rule us","screen.clayfolk.demand.destroy":"%s is outside and wants us gone","screen.clayfolk.demand.might":"Strength: %s of theirs, %s of ours","screen.clayfolk.war.deposit":"War on %s, for its clay","screen.clayfolk.war.rule":"War on %s, to rule it","screen.clayfolk.war.destroy":"War on %s, to tear it down","screen.clayfolk.war.ready":"They leave in %s days. Weapons: %s%%","screen.clayfolk.war.ready.1": "They leave in a day. Weapons: %2$s%%","screen.clayfolk.war.ready.0": "They leave today. Weapons: %2$s%%","screen.clayfolk.war.secret":"They are making weapons, and hide them","screen.clayfolk.liege":"Answers to %s","screen.clayfolk.rules":"Cities that answer to it: %s","chronicle.clayfolk.bowed":"%s came to answer to %s.","chronicle.clayfolk.destroyed":"%s was torn down by soldiers from %s.",
"message.clayfolk.stage":"%s is now a %s","message.clayfolk.moved":"%s has packed up and moved on","message.clayfolk.fell":"%s has fallen silent",
"message.clayfolk.turned":"%s has changed its mind about you","message.clayfolk.volunteer":"%s steps forward and wants to go with you","message.clayfolk.hunter":"A %s is stalking %s",
"message.clayfolk.raid_won":"%s has beaten off a raid","message.clayfolk.raid_lost":"Raiders have broken into %s",
"stage.clayfolk.0":"camp","stage.clayfolk.1":"settlement","stage.clayfolk.2":"village","stage.clayfolk.3":"town","stage.clayfolk.4":"city",
"screen.clayfolk.kind":"%s %s","screen.clayfolk.people":"%s people","screen.clayfolk.clay":"%s clay","screen.clayfolk.pieces":"%s pieces",
"screen.clayfolk.job.rest":"rest","screen.clayfolk.job.dig":"dig","screen.clayfolk.job.haul":"haul","screen.clayfolk.job.build":"build","screen.clayfolk.job.scout":"scout",
"screen.clayfolk.hint.1":"Give clay, stone or wood at the fire.","screen.clayfolk.hint.2":"Crouch twice, quickly, to greet them.",
"theory.clayfolk.unknown":"They are not sure what you are","theory.clayfolk.feeder":"They think you bring food and clay","theory.clayfolk.disaster":"They think you are a disaster",
"theory.clayfolk.guardian":"They think you guard them","theory.clayfolk.thief":"They think you are a thief","theory.clayfolk.weather":"They think you are a kind of weather",
"approach.clayfolk.avoid":"so they keep out of your way","approach.clayfolk.study":"so they are watching you","approach.clayfolk.trade":"so they hope to trade",
"approach.clayfolk.drive_off":"so they want you gone","approach.clayfolk.kill":"so they mean to bring you down","approach.clayfolk.appease":"so they leave you presents",
"note.clayfolk.from":"Left by someone from %s",
"note.clayfolk.watched.1":"it sits. it eats. why","note.clayfolk.watched.2":"BIG. sleeps in box","note.clayfolk.watched.3":"has 2 legs like us. more leg",
"note.clayfolk.sorry.1":"we stop. you stop?","note.clayfolk.sorry.2":"sorry for arrows","note.clayfolk.sorry.3":"flower. for not stepping",
"note.clayfolk.avoid.1":"hide. it comes back","note.clayfolk.avoid.2":"no one move","note.clayfolk.avoid.3":"be a rock",
"note.clayfolk.study.1":"who is it for","note.clayfolk.study.2":"watch the big one","note.clayfolk.study.3":"count its fingers",
"note.clayfolk.trade.1":"you want? we want","note.clayfolk.trade.2":"look on mat","note.clayfolk.trade.3":"good swap. no step",
"note.clayfolk.drive_off.1":"GO AWAY BIG","note.clayfolk.drive_off.2":"this is OUR mud","note.clayfolk.drive_off.3":"we have many arrow",
"note.clayfolk.kill.1":"we get the knees","note.clayfolk.kill.2":"it falls. all things fall","note.clayfolk.kill.3":"tonight. bring ladder",
"note.clayfolk.appease.1":"please have flower","note.clayfolk.appease.2":"we were wrong. you are big","note.clayfolk.appease.3":"not food. we are not food"})
w('lang/en_us.json',L)
