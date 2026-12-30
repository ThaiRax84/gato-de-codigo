
from playwright.sync_api import sync_playwright
from PIL import Image
import base64,io,re,glob,os
from pathlib import Path
R=Path(__file__).resolve().parent.parent
(R/'out').mkdir(exist_ok=True)
D=(R/'app/res/drawable-nodpi').as_posix()+'/'
for f in glob.glob(D+'*'):os.remove(f)
with sync_playwright() as p:
    b=p.chromium.launch();pg=b.new_page();pg.on('pageerror',lambda e:print('ERR',e))
    pg.goto((R/'gen/gen.html').as_uri());o=pg.evaluate('genera()');b.close()
ims={}
for k,v in o.items():
    d=base64.b64decode(v.split(',')[1]);open(D+'p_'+k+'.png','wb').write(d);ims[k]=Image.open(io.BytesIO(d)).convert('RGBA')
    open(D+k+'.xml','w').write('<?xml version="1.0" encoding="utf-8"?>\n<bitmap xmlns:android="http://schemas.android.com/apk/res/android" android:src="@drawable/p_%s" android:filter="false" android:antialias="false"/>\n'%k)
g={}
for k in o:
    if k.startswith('bg_') or k=='escritorio':continue
    a,i=k.rsplit('_',1);g.setdefault(a,[]).append(int(i))
x='<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
for a,l in g.items():x+='<array name="%s">\n'%a+''.join('<item>@drawable/%s_%d</item>\n'%(a,i) for i in sorted(l))+'</array>\n'
open(R/'app/res/values/arrays.xml','w').write(x+'</resources>\n')
print({a:len(l) for a,l in g.items()},len(o),sum(os.path.getsize(f) for f in glob.glob(D+'*.png')))
# hoja de revision
rows=[('piensa',['wr_0','wr_1','wr_2','wr_3','wl_20','tr_12','tl_15','sa_5','sb_2']),('escribe',['escribe_%d'%i for i in range(0,18,2)]),('prueba',['prueba_%d'%i for i in(0,4,9,13,17,21,24,29,35)]),('permiso',['permiso_%d'%i for i in range(9)]),('listo',['listo_%d'%i for i in range(0,27,3)]),('duerme',['duerme_%d'%i for i in range(0,36,4)])]
S=Image.new('RGB',(9*226,6*58))
for r,(bg,fs) in enumerate(rows):
    for c,f in enumerate(fs):
        m=ims['bg_'+bg].copy();m.alpha_composite(ims[f]);S.paste(m.convert('RGB'),(c*226,r*58))
S.save(R/'out/frames.png')
# icono: cabeza
m=Image.new('RGBA',(36,36),'#8fb8ff');h=ims['sa_2'].crop((58,20,94,56));m.alpha_composite(h)
os.makedirs(R/'app/res/mipmap-xxxhdpi',exist_ok=True)
m.resize((216,216),0).save(R/'app/res/mipmap-xxxhdpi/ic.png')
m=ims['bg_piensa'].copy();m.alpha_composite(ims['tr_12']);m.resize((896,224),0).save(D+'preview.png')
# icono de la notificacion: silueta blanca de las orejas y la cara
o=Image.new('RGBA',h.size);o.paste((255,255,255,255),mask=h.split()[3].point(lambda a:255 if a>200 else 0))
o=o.crop((0,0,36,20));o=o.crop(o.getbbox());m=Image.new('RGBA',(32,32));m.paste(o,((32-o.width)//2,(32-o.height)//2))
m.resize((96,96),0).save(D+'aviso.png')
# escenas del instalador y de la pagina
for ruta,fondo,cuadro in (('pc/escenas/espera','piensa','sa_2'),('docs/escenas/espera','piensa','sa_2'),('pc/escenas/fiesta','listo','listo_4'),('pc/escenas/duerme','duerme','duerme_8')):
    m=ims['bg_'+fondo].copy();m.alpha_composite(ims[cuadro])
    (R/ruta).parent.mkdir(parents=True,exist_ok=True);m.save(R/(ruta+'.png'),optimize=True)
