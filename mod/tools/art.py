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
# the figure held in the hand is drawn by the game itself (PersonItem.java), with skins it makes from the clay texture
disp={'gui':{'rotation':[20,-30,0],'translation':[0,-1,0],'scale':[1.05]*3},'ground':{'translation':[0,2,0],'scale':[.55]*3},
 'fixed':{'rotation':[0,180,0],'translation':[0,0,0],'scale':[1]*3},'head':{'translation':[0,14,0],'scale':[1]*3},
 'thirdperson_righthand':{'rotation':[70,0,0],'translation':[0,2,1],'scale':[.55]*3},'thirdperson_lefthand':{'rotation':[70,0,0],'translation':[0,2,1],'scale':[.55]*3},
 'firstperson_righthand':{'rotation':[0,150,0],'translation':[0,3,0],'scale':[.62]*3},'firstperson_lefthand':{'rotation':[0,-150,0],'translation':[0,3,0],'scale':[.62]*3}}
def w(p,o): open(R+p,'w').write(json.dumps(o,indent='\t')+'\n')
w('models/item/companion.json',{'gui_light':'front','textures':{'particle':'minecraft:block/clay'},'display':disp})
mod=lambda m:{'type':'minecraft:model','model':'clayfolk:item/'+m}
w('items/companion.json',{'model':{'type':'minecraft:special','base':'clayfolk:item/companion','model':{'type':'clayfolk:person'}}})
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
    'display':{'gui':{'rotation':[12,160,0],'translation':[1.5,0,0],'scale':[1.1,1.1,1.1]},'fixed':{'rotation':[0,180,0],'translation':[0,0,0],'scale':[1,1,1]},'ground':{'translation':[0,2,-3],'scale':[.5]*3},
        **{h+'person_righthand':{'rotation':r,'translation':t,'scale':[.45]*3} for h,r,t in(('third',[75,45,0],[0,2.5,0]),('first',[0,160,0],[0,3,0]))}},'elements':[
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
 "message.clayfolk.heart":"%s keeps it for the heart of a golem",
"message.clayfolk.pit.begun":"The empire of %s has begun to make a colossus","message.clayfolk.pit.left":"%s has given up on its colossus","screen.clayfolk.pit":"Colossus: %s%%","chronicle.clayfolk.pit":"The empire of %s began to make a colossus.","chronicle.clayfolk.colossus":"The colossus of %s got up and walked.","message.clayfolk.shoulder":"It only lets good friends of its city up","entity.clayfolk.colossus":"Clay Colossus","entity.clayfolk.clay_boulder":"Lump of Clay","screen.clayfolk.golems.colossus":"Giants: %s brutes, %s golems, colossus","message.clayfolk.demand.colossus":"A colossus walks at the head of their army",
"wall.clayfolk.1":"stick fence","wall.clayfolk.2":"wall of earth and logs","wall.clayfolk.3":"stone wall","wall.clayfolk.4":"great wall","message.clayfolk.wall":"%s has finished its %s","screen.clayfolk.wall":"Around it: a %s","screen.clayfolk.wall.part":"Around it: a %s (%s%%)",
"block.clayfolk.hearth":"Tiny Hearth","block.clayfolk.trade_mat":"Trade Mat","item.clayfolk.companion":"Clay Companion","item.clayfolk.leaf_hat":"Leaf Hat",
"entity.clayfolk.soldier":"Clay Soldier","entity.clayfolk.thrown_soldier":"Thrown Clay Soldier","entity.clayfolk.tiny_arrow":"Tiny Arrow",
"tooltip.clayfolk.stray":"Belongs to nobody but you","tooltip.clayfolk.from":"From %s","tooltip.clayfolk.hurt":"Knocked out. Hold a clay ball in your other hand to mend",
"message.clayfolk.offer":"They offer %s %s for %s %s","message.clayfolk.knocked_out":"%s is out cold and needs a clay ball","message.clayfolk.behind":"%s tugs your sleeve: %s behind you!",
"message.clayfolk.clay":"%s points %s  Clay, %s blocks","message.clayfolk.horn":"A tiny horn sounds. They have seen you","message.clayfolk.hide":"They scatter and hide. Crouch to look harmless","message.clayfolk.crowded":"Another camp is too near for them to start their own","tooltip.clayfolk.plain":"Craft it with a dye to stain its clay","tooltip.clayfolk.stained":"%s clay, with no city yet","tooltip.clayfolk.free":"Crouch and use on the ground to set down. Four together start a camp","message.clayfolk.cold":"Nobody is home",
"message.clayfolk.runner":"%s has sent a runner to %s","message.clayfolk.letter.given":"%s trusts you with a letter to %s","message.clayfolk.letter.way":"To %s  %s  %s blocks","message.clayfolk.letter.sealed":"It is sealed, and meant for %s. Crouch to open it anyway","message.clayfolk.letter.wrong":"This letter is for %s","message.clayfolk.letter.back":"%s has taken its letter back","message.clayfolk.letter.read":"%s has got a letter from %s","message.clayfolk.letter.yours":"%s is glad of the letter you brought from %s","message.clayfolk.letter.nosy":"%s sees that someone has opened the letter from %s","message.clayfolk.letter.old":"Nobody in %s was waiting for this letter any more","message.clayfolk.letter.lost":"%s has given up on the letter it gave you","message.clayfolk.gear.lent":"%s will put your %s to good use","message.clayfolk.gear.full":"%s has one of these already","message.clayfolk.gear.back":"You have your %s back","message.clayfolk.gear.busy":"They are out with your %s. Ask again later","message.clayfolk.gear.worn":"%s has worn out your %s","message.clayfolk.fire.out":"%s has put out a fire","item.clayfolk.letter":"Letter","item.clayfolk.clay_shovel":"Tiny Shovel","item.clayfolk.clay_pot":"Tiny Pot","item.clayfolk.clay_trowel":"Tiny Trowel","tooltip.clayfolk.letter.from":"From %s","tooltip.clayfolk.letter.to":"To %s","tooltip.clayfolk.letter.sealed":"Sealed","tooltip.clayfolk.letter.opened":"The seal is broken",
"message.clayfolk.caravan":"%s has sent a caravan to %s with %s","message.clayfolk.traded":"The caravan of %s is back from %s with %s","message.clayfolk.robbed":"A caravan from %s has been robbed by %s","message.clayfolk.held_off":"A caravan from %s has beaten off robbers from %s","good.clayfolk.clay":"%s clay","good.clayfolk.stone":"%s stone","good.clayfolk.wood":"%s wood","good.clayfolk.gunpowder":"%s gunpowder","good.clayfolk.glowstone":"%s glowstone","good.clayfolk.books":"%s books","good.clayfolk.gold":"%s gold","good.clayfolk.copper":"%s copper",
"message.clayfolk.buys_peace":"%s sends %s clay to %s, to be left in peace","message.clayfolk.paid":"%s has taken %s clay from %s to leave them in peace","chronicle.clayfolk.paid":"%s took clay from %s for peace.",
"message.clayfolk.rumor":"They say in %s: %s","message.clayfolk.known":"They have heard of you in %s: %s","rumor.clayfolk.someone":"a giant","rumor.clayfolk.giver.1":"%s gives clay away","rumor.clayfolk.giver.2":"%s brings clay by the cartload","rumor.clayfolk.giver.3":"wherever %s steps, clay grows","rumor.clayfolk.guardian.1":"%s stood up for clay people","rumor.clayfolk.guardian.2":"%s chased off a whole army","rumor.clayfolk.guardian.3":"%s holds up the sky so it cannot fall on us","rumor.clayfolk.killer.1":"%s hits clay people","rumor.clayfolk.killer.2":"%s tramples whole camps","rumor.clayfolk.killer.3":"%s eats clay people for breakfast","rumor.clayfolk.thief.1":"%s took a block of clay","rumor.clayfolk.thief.2":"%s empties whole stores","rumor.clayfolk.thief.3":"%s eats houses",
"message.clayfolk.allied":"%s and %s are allies now","message.clayfolk.alliance_over":"The alliance between %s and %s has run out","message.clayfolk.rescue":"%s sends %s soldiers to help %s","message.clayfolk.helped":"%s soldiers from %s have come to help %s","screen.clayfolk.ally":"Allied with %s","screen.clayfolk.allies":"Allies: %s","chronicle.clayfolk.allied":"%s and %s became allies.",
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
# The advancements. "what" is one of the names in Found.java, and all of them are needed if there are several.
DATA=os.path.join(R,'../../data/clayfolk/')
def dw(p,o):
    os.makedirs(os.path.dirname(DATA+p),exist_ok=True); json.dump(o,open(DATA+p,'w'),indent='\t'); open(DATA+p,'a').write('\n')
def adv(name,parent,icon,title,text,*what,frame='task',hidden=False,criteria=None,any=False):
    c=criteria or {k:{'trigger':'clayfolk:found','conditions':{'what':k}} for k in what}
    key='advancements.clayfolk.'+name; L[key+'.title'],L[key+'.description']=title,text
    show={'icon':{'id':icon},'title':{'translate':key+'.title'},'description':{'translate':key+'.description'},'frame':frame}
    if hidden: show['hidden']=True
    if parent is None: show.update(background='minecraft:block/clay',announce_to_chat=False)
    o={**({'parent':'clayfolk:clayfolk/'+parent} if parent else {}),'display':show,'criteria':c,'requirements':[list(c)] if any else [[k] for k in c],'sends_telemetry_event':False}
    dw('advancement/clayfolk/'+name+'.json',o)
def holds(items): return {'made':{'trigger':'minecraft:inventory_changed','conditions':{'items':[{'items':items}]}}}
adv('root',None,'minecraft:clay_ball','Clayfolk','There is smoke, and nobody lives here','smoke','person',any=True)
adv('person','root','clayfolk:companion','They Are Real','Get a good look at one of the clay people','person')
adv('wave','person','minecraft:leather_boots','Smaller Than You Look','Crouch twice, quickly, and have one wave back','wave')
adv('gift','wave','minecraft:clay','An Offering','Give something at one of their fires','gift')
adv('trade','gift','minecraft:brown_carpet','Fair Swap','Take what lies on their mat, and leave what they ask for','trade')
adv('gate','gift','minecraft:oak_fence_gate','Come In','Have a gate opened for you','gate')
adv('friend','gate','minecraft:poppy','The Good Giant','Be a dear friend to a city','friend',frame='goal')
adv('letter','gate','clayfolk:letter','Long Legs, Fast Post','Bring a letter to where it belongs, unopened','letter')
adv('nosy','letter','minecraft:shears','It Was Sealed','Read what was not meant for you','nosy',hidden=True)
adv('stand','gate','minecraft:shield','Big Shoulders','Stand with a city while an army waits outside it','stand',frame='goal')
adv('pocket','person','minecraft:leather','Pocket Friend','Take one of them along',criteria=holds('clayfolk:companion'))
adv('colour','pocket','minecraft:orange_dye','Your Own Colours','Start a camp with dyed soldiers','colour',frame='goal')
adv('tree','person','minecraft:ladder','Upstairs','Find a home in a tree','tree')
adv('rider','person','minecraft:saddle','Saddled Up','See one of them ride an animal','rider')
adv('giant','person','minecraft:brick','They Made a Bigger One','Meet a giant of clay','brute','golem',any=True)
adv('avatar','giant','minecraft:diamond','Eye to Eye','Meet one that is as tall as you','avatar')
adv('like','avatar','minecraft:player_head','A Good Likeness','Be the one a city makes its statue of','like',hidden=True,frame='goal')
adv('hunted','avatar','minecraft:goat_horn','They Remember','Be hunted by something that looks like you','hunted',hidden=True)
adv('victor','avatar','minecraft:diamond_sword','Only Clay','Bring down an avatar',frame='challenge',criteria={'fell':{'trigger':'minecraft:player_killed_entity','conditions':{'entity':{'type':'minecraft:entity_properties','entity':'this','predicate':{'minecraft:entity_type':'clayfolk:avatar'}}}}})
adv('army','person','minecraft:note_block','Tiny Drums','See an army draw up outside a city','army')
adv('city','person','minecraft:bricks','It Has Streets','Look out over a whole city of them','city')
W=['bell','lighthouse','colosseum','library']
adv('wonder','city','minecraft:bell','Built by Small Hands','See a finished wonder',*['wonder.'+x for x in W],any=True)
adv('wonders','wonder','minecraft:spyglass','The Grand Tour','See all four of the wonders',*['wonder.'+x for x in W],frame='challenge')
adv('history','wonder','minecraft:written_book','A Small History','Have a library copy its chronicle into a book of yours','history')
adv('altar','wonder','minecraft:amethyst_shard','Not Made by You','Hold something that is only made at an altar',criteria=holds('#clayfolk:from_altars'))
adv('small','friend','clayfolk:shrinking_potion','Eye Level','Be as small as they are, and have a city notice','small')
adv('guest','small','minecraft:oak_door','Mind Your Head','Step inside one of their houses','guest',frame='goal')
adv('feast','city','minecraft:torch','Late Tonight','Be there while a city dances','feast')
adv('quiet','feast','minecraft:candle','Hat Off','Be there on the quiet day after a lost raid','quiet')
adv('empire','city','minecraft:white_banner','Under One Flag','See the flag of an empire','empire')
adv('great','empire','minecraft:stone_bricks','All the Way Round','See the wall of an empire that has closed its border','wall.great',frame='goal')
adv('side','empire','minecraft:writable_book','A Word in Their Ear','Lay a banner at the fire of a city that is unhappy with its ruler','side')
adv('ranks','side','minecraft:iron_helmet','In the Front Row','Stand with an army that has come to bring a city back','ranks',frame='goal')
adv('heart','giant','minecraft:blaze_rod','Something That Beats','Give a town a heart for its next golem','heart')
adv('made','altar','minecraft:amethyst_cluster','One From Each','Take something you had made from the altar of each of the four wonders',*['made.'+x for x in W],frame='challenge')
adv('stomp','person','minecraft:iron_boots','Watch Your Feet','You felt that, and so did they','stomp',hidden=True)
# Those that this version has.
dw('tags/item/from_altars.json',{'values':[{'id':'clayfolk:'+x,'required':False} for x in('listening_ear','waking_lump','champion_clay','memory_tablet')]})
# The notebook: what a player would write about what they saw. No rules, and no numbers they could not know.
L['item.clayfolk.notebook']='Field Notebook'
for k,v in {
'title':'Field Notes','about':'on the small people, as far as I have seen them','nothing':'Nothing yet.\n\nBut I have heard of smoke where nobody lives. I should go and look.',
'met':'Found on day %s, near %s, %s',
'stage.0':'A fire, and very little around it.','stage.1':'Huts around a fire. They mean to stay.','stage.2':'A village by now. I lose count of them.','stage.3':'A town. It takes a while to walk around it.',
'stage.4':'A whole city, no higher than my chest.','stage.5':'The greatest I know of. Somebody planned this.','stage.gone':'Cold ash, and walls falling in. Nobody lives here now.',
'mood.unknown':'I do not think they have noticed me.','mood.avoid':'They hide when I come close.','mood.study':'They are watching me. One of them drew something.','mood.trade':'They look at my pockets a lot.',
'mood.drive_off':'They want me gone.','mood.kill':'They mean to bring me down. I should not sleep near here.','mood.appease':'They leave me little presents. I think they are afraid.','mood.friend':'They come running when they see me. Nicely.','mood.gone':'',
'chapter.people':'The small people','chapter.giants':'The bigger ones','chapter.animals':'Their animals','chapter.walls':'Walls','chapter.wonders':'Wonders','chapter.me':'What I did','chapter.wonder':'What I wonder',
'smoke':'Smoke, from a fire no bigger than my hand.','person':'They are made of clay. They walk, and they carry things.','role.scout':'Some go out alone and look at everything.','role.guard':'Some walk around at the edge and look outwards.',
'role.archer':'Some have bows. The arrows sting.','role.shield':'Some hide behind a shield as big as they are.','role.pike':'Some carry very long sticks, the pointed end first.','role.warrior':'Some have swords, and like to show them.',
'role.fuser':'One carried something that hissed. I kept away.','role.envoy':'Some come to talk, or whatever it is they do.','city':'They have cities. Real ones, with streets.','tree':'Some live up in the trees.','army':'They stood in rows, with drums, and waited.',
'empire':'Several of their cities fly the same flag.','feast':'They dance! With torches, half the night.','quiet':'Today nobody worked. They stood there and were quiet, so I was too.',
'heart.fire':'One has fire in its chest. It has baked quite hard.','heart.echo':'One can shout. My ears hurt from it.','heart.sea':'One has something blue in its chest, and the rain runs off it.',
'wall.great':'The long walls meet. They go all the way round a whole country.',
'made.bell':'Their bell altar made me an ear that listens.','made.lighthouse':'The altar by the lighthouse made me a lump of clay that wants to wake up.','made.colosseum':'The altar at the arena made me clay for a champion.','made.library':'The altar in the library made me a tablet that remembers.',
'brute':'One comes up to my waist. The others work around it.','golem':'One is far taller than I am. Its steps shake the grass.','avatar':'One is exactly as tall as I am. It looked back at me.','like':'It has my face. They made it have my face.','hunted':'It came after me. It did not get tired.',
'rider':'They ride! They hold on with both hands.','animal.chicken':'A chicken that follows them home.','animal.rabbit':'A rabbit that waits to be told.','animal.cat':'A cat of theirs. It does as it likes.','animal.fox':'A fox that did not eat anybody.','animal.frog':'A frog, and it lets them sit on it.',
'animal.spider':'A spider. They are braver than I am.','animal.bee':'A bee. So they can fly, a little.','animal.axolotl':'An axolotl, for the water.','animal.silverfish':'A silverfish, on their side for once.',
'wall.1':'A fence of sticks. I can step over it.','wall.2':'A wall of earth and logs.','wall.3':'A wall of stone. It must have taken them ages.','wall.4':'A wall too high for me to jump.','wall.long':'A wall across open land, with no city behind it.','gate':'They opened a gate for me.',
'wonder.bell':'A tower with a great bell.','wonder.lighthouse':'A lighthouse. I could find my way home by it.','wonder.colosseum':'An arena, with seats all around.','wonder.library':'A hall full of books. Tiny books.','history':'I have a copy of their history. It is mostly about each other.',
'wave':'I crouched, and one of them waved back.','gift':'I gave them something at their fire.','trade':'I took what was on the mat and left what they wanted.','friend':'I think I have friends down there.','letter':'I carried a letter for them.','nosy':'I read a letter that was not for me. They noticed.',
'stand':'I stood by them when an army came.','colour':'I made some of them myself, and they lit a fire.','side':'I left a banner at their fire. They knew what I meant.','ranks':'I stood with an army. A giant looks different from behind, I think.','heart':'I gave them something that beats. They held it with four hands.','small':'I was as small as they are. The grass was up to my neck.','guest':'I have been in one of their houses. I did not touch anything.','stomp':'I did not look where I stepped. I am sorry.',
'why.person':'Who made that smoke?','why.wave':'Would they be less afraid if I crouched?','why.gift':'If I held something out to their fire, would they take it?','why.trade':'Is there anything of mine that they want?','why.tree':'Why do some of them look up at the trees?',
'why.golem':'What is all that clay for?','why.gate':'Would they ever let me in?','why.rider':'Do they walk everywhere?','why.colour':'What if I made a few myself, all in one colour?','why.avatar':'They keep looking at how tall I am. Why?','why.letter':'How does one city know about the next?',
'why.wonder':'What do they build when they have everything?','why.stand':'What would I do if somebody attacked them?','why.small':'What does it look like from down there?','why.guest':'Would I fit through one of their doors now?','why.side':'Is every city happy under that flag?','why.heart':'Could one of the big ones have a heart?','why.feast':'What do they do when things go well?','why.history':'Would they write in an empty book of mine?'}.items(): L['notebook.clayfolk.'+k]=v
dw('recipe/notebook.json',{'type':'minecraft:crafting_shapeless','category':'misc','ingredients':['minecraft:book','minecraft:clay_ball'],'result':{'id':'clayfolk:notebook'}})
dw('advancement/recipes/misc/notebook.json',{'parent':'minecraft:recipes/root','criteria':{'has_clay':{'trigger':'minecraft:inventory_changed','conditions':{'items':[{'items':'minecraft:clay_ball'}]}},
 'has_the_recipe':{'trigger':'minecraft:recipe_unlocked','conditions':{'recipes':'clayfolk:notebook'}}},'requirements':[['has_the_recipe','has_clay']],'rewards':{'recipes':['clayfolk:notebook']}})
w('models/item/notebook.json',{'parent':'minecraft:item/generated','textures':{'layer0':'clayfolk:item/notebook'}}); w('items/notebook.json',{'model':mod('notebook')})
# a grey book with a thumb print of clay on it, and a loose page
BOOK=['................','...oooooooooo...','..occcccccccoo..','..occcccccccop..','..occcmmmcccop..','..occmhhmmccop..','..occmhmmmccop..','..occmmmmmccop..','..occcmmmcccop..','..occcccccccop..','..ocbbcccccbop..','..occcccccccop..','..oppppppppppo..','..oeeeeeeeeeoo..','...oooooooooo...','................']
INK={'o':hx(0x3b332c),'c':hx(0x7a5b3e),'b':hx(0x5f4630),'m':hx(0x9aa1b0),'h':hx(0xc2c8d4),'p':hx(0xefe6d0),'e':hx(0xcfc3a6)}
i=Image.new('RGBA',(16,16))
for y,row in enumerate(BOOK):
    for x,ch in enumerate(row):
        if ch!='.': i.putpixel((x,y),INK[ch]+(255,))
i.save(R+'textures/item/notebook.png')
L.update({'item.clayfolk.shrinking_potion':'Shrinking Potion','effect.clayfolk.shrunk':'Shrunk',
'message.clayfolk.small.friend':'%s cheers. You are one of them now, nearly','message.clayfolk.small.curious':'%s has never seen a giant this small. They come to look','message.clayfolk.small.shy':'%s does not hide from someone this small',
'message.clayfolk.small.fierce':'%s sees how small you are, and picks up its weapons','message.clayfolk.small.present':'%s has something for you to drink','message.clayfolk.small.heavy':'They are as big as you are now',
'message.clayfolk.small.tight':'There is no room to grow here'})
w('models/item/shrinking_potion.json',{'parent':'minecraft:item/generated','textures':{'layer0':'clayfolk:item/shrinking_potion'}}); w('items/shrinking_potion.json',{'model':mod('shrinking_potion')})
FLASK=['................','......oooo......','......okko......','.......gg.......','......g..g......','......g..g......','.....g....g.....','....g......g....','...gccccccccg...','...gchccccccg...','...gchccmmccg...','...gcccmmmmcg...','...gccccccccg...','....gccccccg....','.....gggggg.....','................']
FI={'o':(0x5f,0x46,0x30,255),'k':(0x9a,0x74,0x4e,255),'g':(0xb9,0xd3,0xdc,255),'c':(0x9a,0xa1,0xb0,255),'h':(0xe4,0xe9,0xf2,255),'m':(0x6d,0x74,0x86,255)}
def draw(rows,ink,path):
    i=Image.new('RGBA',(len(rows[0]),len(rows)))
    for y,row in enumerate(rows):
        for x,ch in enumerate(row):
            if ch!='.': i.putpixel((x,y),ink[ch])
    os.makedirs(os.path.dirname(R+path),exist_ok=True); i.save(R+path)
draw(FLASK,FI,'textures/item/shrinking_potion.png')
# a big outline, and a small figure in it
MAN=['..................','......dddddd......','......d....d......','......d....d......','......dddddd......','....dd......dd....','....d........d....','....d...aa...d....','....d...aa...d....','....d..aaaa..d....','....dd.aaaa.dd....','......d.aa.d......','......d.aa.d......','......d.aa.d......','......d.aa.d......','......da..ad......','......dddddd......','..................']
draw(MAN,{'d':(0x6d,0x74,0x86,150),'a':(0xc2,0xc8,0xd4,255)},'textures/mob_effect/shrunk.png')
# What they sound like: the game's own sounds, higher and softer. For each the sound, its volume and its pitch.
SOUNDS={
'voice.talk':('Clay people talk',[('entity.villager.ambient',.33,1.8),('entity.villager.ambient',.33,1.9),('entity.parrot.ambient',.37,1.75),('entity.wandering_trader.ambient',.15,1.85)]),
'voice.greet':('Clay person greets',[('entity.parrot.ambient',.75,1.85),('entity.villager.yes',.45,1.9)]),
'voice.afraid':('Clay person squeaks',[('entity.villager.no',.37,1.9),('entity.allay.hurt',.25,1.25)]),
'voice.dance':('Clay people sing',[('entity.villager.celebrate',.35,1.9),('entity.parrot.ambient',.6,1.9),('entity.villager.ambient',.5,1.7)]),
'voice.mourn':('Clay person sighs',[('entity.villager.no',.15,1.4),('entity.villager.ambient',.27,1.35)]),
'work.hammer':('Tiny hammers tap',[('block.wood.hit',.24,1.7),('block.mud_bricks.hit',.24,1.6),('block.decorated_pot.hit',.21,1.8)]),
'work.dig':('Tiny shovels dig',[('block.gravel.hit',.24,1.5),('block.mud.hit',.2,1.4)]),
'work.sweep':('Tiny broom sweeps',[('item.brush.brushing.generic',.7,1.5)]),
'market.murmur':('Tiny market bustles',[('entity.villager.trade',.2,1.8),('block.decorated_pot.insert',.15,1.6),('block.barrel.open',.08,1.85)]),
'giant.step':('Clay giant walks',[('entity.iron_golem.step',1,1)]),
'wonder.toll':('Great bell tolls',[('block.bell.use',.083,.65)])}
w('sounds.json',{k:{'subtitle':'subtitles.clayfolk.'+k,'sounds':[{'name':'minecraft:'+n,'type':'event','volume':v,'pitch':p} for n,v,p in s]} for k,(t,s) in SOUNDS.items()})
for k,(t,s) in SOUNDS.items(): L['subtitles.clayfolk.'+k]=t
L.update({'options.clayfolk.voices':'Clay People','options.clayfolk.voices.about':'How loud the voices and the work of the clay people are'})
# What whoever runs the world can choose.
for k,(t,d) in {
'new_camps':('New clay camps','How many wandering clay people turn up and start camps. With none, no new camps appear by themselves. Those that players make always do, and so do the first ones of a new world.'),
'clay_wars':('Wars between clay cities','Peaceful cities never go to war or rob anyone by themselves, and stop getting ready for a war. Small camps near a bigger town of friends move in there instead, but not camps that know a player. An army that has left finishes its trip. No avatar hunts a player there. They still defend themselves.'),
'avatar_hunts':('Avatars hunt players','Whether the avatar of a city that hates a player comes for them at night. Never in a world with peaceful cities. It still defends itself and its city.'),
'clay_giants':('Cities shape clay giants','Brutes, golems and colossi. Without this they shape no new ones. Those that are there stay.'),
'clay_avatars':('Cities shape avatars','Without this they shape no new ones. One that is being shaped goes back into the store. Those that are there stay.'),
'most_camps':('Most clay cities at once','No new camps start by themselves while this many cities and camps are alive. None is ever removed.'),
'camp_distance':('How far out new clay camps start','In blocks to each side of where the world began. Cities that are farther out stay.')}.items():
    L['gamerule.clayfolk.'+k]=t; L['gamerule.clayfolk.'+k+'.description']=d
L.update({'gamerule.clayfolk.new_camps.none':'None','gamerule.clayfolk.new_camps.few':'Few','gamerule.clayfolk.new_camps.usual':'Usual','gamerule.clayfolk.new_camps.many':'Many',
'gamerule.clayfolk.clay_wars.peaceful':'Peaceful','gamerule.clayfolk.clay_wars.usual':'Usual','gamerule.clayfolk.clay_wars.fierce':'Fierce'})
w('lang/en_us.json',L)
# a scrap torn off something, with a few crooked words on it
NOTE=["................","...oooooo.......","..oppppppoooo...","..opiippippppo..","..oppppppppppo..","..opiiipiippo...","..oppppppppppo..","..opipiiippppo..","..oppppppppppo..","..opiipiipippo..","..opppppppppo...","..oopppppppo....","....opopppo.....",".....o.ooo......","................","................"]
n=Image.new('RGBA',(16,16),(0,0,0,0))
for y,r in enumerate(NOTE):
    for x,c in enumerate(r):
        if c!='.': n.putpixel((x,y),{'o':(140,112,74),'p':(240,228,200),'i':(74,58,50)}[c]+(255,))
n.save(R+'textures/item/note.png')
w('models/item/note.json',{'parent':'minecraft:item/generated','textures':{'layer0':'clayfolk:item/note'}}); w('items/note.json',{'model':mod('note')})
# a leather bag with string round its neck, and with someone looking out of it
POUCH=["................","................","................",".....bb..bb.....","....bLLbbLLb....",".....bLLLLb.....",".....ssssss.....",".....bLLLLbs....","....bLLLLLLbs...","...bLLHLLLLLb...","..bLLHLLLLLLLb..","..bLLLLLLLLLLb..","..bLLLLLLLLDLb..","..bDLLLLLLDDLb..","...bbDDDDDDbb...",".....bbbbbb....."]
HEADS=["................","....cccc........","....cCCc.cccc...","....kCkc.cCCc...","....cCCc.kCkc...",".....cccbcccb..."]
PC={'b':(74,44,24),'L':(158,98,56),'H':(196,134,84),'D':(122,72,40),'s':(228,220,204),'c':(128,138,156),'C':(172,182,200),'k':(40,40,48)}
for name,rows in(('pouch',POUCH),('pouch_full',HEADS+POUCH[6:])):
    n=Image.new('RGBA',(16,16),(0,0,0,0))
    for y,r in enumerate(rows):
        for x,c in enumerate(r):
            if c!='.': n.putpixel((x,y),PC[c]+(255,))
    n.save(R+f'textures/item/{name}.png'); w(f'models/item/{name}.json',{'parent':'minecraft:item/generated','textures':{'layer0':'clayfolk:item/'+name}})
w('items/pouch.json',{'model':{'type':'minecraft:select','property':'minecraft:custom_model_data','index':0,'cases':[{'when':'full','model':mod('pouch_full')}],'fallback':mod('pouch')}})
