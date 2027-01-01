"""Разделя логото на слоеве. Сборът „изгасено + светлини“ дава оригинала."""
import os, sys
import numpy as np
from PIL import Image
from scipy import ndimage as nd
SRC=os.path.join(os.path.dirname(os.path.abspath(__file__)),'logo.png')
A=np.asarray(Image.open(SRC).convert('RGB')).astype(np.float32); H=2048; K=2048/1932
yy,xx=np.mgrid[0:H,0:H].astype(np.float32); C=1023.5; R=758.5
def sm(e0,e1,x): t=np.clip((x-e0)/(e1-e0),0,1); return t*t*(3-2*t)
# --- рамка: измерен профил r(ъгъл)
deg=np.array([0,5,10,15,20,25,30,35,40,45]); rad=np.array([R/np.cos(np.radians(d)) for d in (0,5,10,15)]+[810,840,876,908.5,929,935.5])
dx,dy=np.abs(xx-C),np.abs(yy-C); rr=np.hypot(dx,dy); th=np.degrees(np.arctan2(np.minimum(dx,dy),np.maximum(dx,dy)))
from scipy.interpolate import PchipInterpolator
edge=rr-PchipInterpolator(deg,rad)(th).astype(np.float32)        # <0 вътре в плочката, 0 по външния ръб
border=sm(-20,-16,edge)*(1-sm(0,4,edge))                            # самата стъклена рамка
inside=1-sm(-20,-16,edge)
# --- пръстен
rx,ry,cx,cy,thick=253*K,132*K,965*K,1368*K,27*K
def ell(ox,oy,ax,ay): return np.hypot((xx-ox)/ax,(yy-oy)/ay)
top=ell(cx,cy,rx,ry); low=ell(cx,cy+thick,rx,ry)
body=np.minimum(top,low); mid=(np.abs(xx-cx)<=rx)&(yy>=cy)&(yy<=cy+thick); body=np.where(mid,np.minimum(body,0.5),body)
ring=1-sm(0.992,1.008,body)                                        # целият диск с дупката
# --- неосветен фон на плочката: гладка повърхнина през тъмните точки
def poly(x,y,n=4): return np.stack([x**i*y**j for i in range(n+1) for j in range(n+1-i)],-1)
u,v=(xx-C)/R,(yy-C)/R
red=A[...,0]-A[...,2]
def fit(mask,n,q=None):
    ys,xs=np.where(mask); s=np.random.default_rng(1).choice(len(ys),min(60000,len(ys)),False); ys,xs=ys[s],xs[s]; P=poly(u[ys,xs],v[ys,xs],n); w=np.ones(len(ys))
    out=[]
    for c in range(3):
        y=A[ys,xs,c]; w=np.ones(len(ys))
        for _ in range(25): k=np.linalg.lstsq(P*w[:,None],y*w,rcond=None)[0]; e=y-P@k; w=np.where(e>1.5,1.5/np.maximum(e,1.5),1.)
        out.append(k)
    return np.stack(out,-1)
dark_in=(edge<-45)&(red<-0.30*A[...,2])&(body>1.25); dark_out=(edge>45)&(red<-4)
tin=(poly(u,v,3)@fit(dark_in,3)).astype(np.float32); tout=(poly(u,v,5)@fit(dark_out,5)).astype(np.float32)
print('точки',dark_in.sum(),dark_out.sum(),'фон вътре',tin[300:1800:500,1024].round(),'вън',tout[60,60].round(),tout[1990,1990].round())
bl=A[...,2:3]; neutral=bl*np.array([0.98,0.98,1.0],np.float32)
base=tin*inside[...,None]+tout*(1-inside)[...,None]
base=base*(1-border[...,None])+np.minimum(neutral,A.max(2,keepdims=True))*border[...,None]
tile=base.copy()                                                    # плочката без пръстена
hole=ell(965*K,1357*K,180*K,90*K); lens=ell(965*K,1384*K,112*K,58*K); cone_ring=(np.abs(xx-cx)<100*K)
rb=neutral.copy()
# в дупката и лещата синьото е от светлината: гаснат
off=1-sm(0.95,1.03,hole); rb=rb*(1-off[...,None])+np.array([19,22,29],np.float32)*off[...,None]
lo=1-sm(0.94,1.02,lens); glass=(34+26*np.clip(1-ell(945*K,1366*K,70*K,30*K),0,1))[...,None]*np.array([.92,.95,1.08],np.float32); rb=rb*(1-lo[...,None])+glass*lo[...,None]
base=tile*(1-ring[...,None])+rb*ring[...,None]
light=np.clip(A-base,0,255); light[...,1:]=np.minimum(light[...,1:],light[...,:1])   # светлината е само топла
err=np.abs(np.clip(base+light,0,255)-A)
print('грешка: средна',err.mean().round(2),'99.9%',np.percentile(err,99.9),'макс',err.max())
# --- чия е светлината
sx=np.abs(xx-965*K)/K; sy=yy/K
line=95+(1350-sy)*0.3695                                            # ръбът на конуса
off=35*np.clip((np.abs(sy-845)-35)/60,0,1)                               # само малката дъга опира в конуса
side=sm(2,9,sx-line-off)*sm(-18,18,(sy-650)-0.75*(435-sx))*sm(0.92,1.10,ell(965*K,1400*K,440*K,190*K))*(1-sm(1400,1440,sy))
fr=sm(-70,-24,edge)
frame=fr; sides=side*(1-fr); center=1-frame-sides

CROP=(104,1944)                                                     # 1840 px от картината = 1024 в приложението
def out(a,box=None,size=1024):
    """a: HxWx3 или HxWx4 (без предварително умножение) -> изрязано до плочката и намалено."""
    if a.shape[2]==4: a=np.concatenate([a[...,:3]*a[...,3:],a[...,3:]*255],2)
    im=[Image.fromarray(a[CROP[0]:CROP[1],CROP[0]:CROP[1],c]).resize((size,size),Image.LANCZOS) for c in range(a.shape[2])]
    a=np.clip(np.stack([np.asarray(x) for x in im],2),0,255)
    if a.shape[2]==4: a=np.concatenate([np.clip(a[...,:3]*255/np.maximum(a[...,3:],1),0,255),a[...,3:]],2)
    return a
def bbox(m,pad=3): ys,xs=np.where(m); return max(xs.min()-pad,0),max(ys.min()-pad,0),min(xs.max()+pad+1,1024),min(ys.max()+pad+1,1024)

if __name__=='__main__':
    res=sys.argv[1]; nod=res+'/drawable-nodpi'; os.makedirs(nod,exist_ok=True)
    rgb=lambda a: Image.fromarray(a.round().astype(np.uint8))
    feather=1-sm(20,150,edge)
    layers={'logo_tile':out(np.concatenate([tile,feather[...,None]],2)),'logo_ring':out(np.concatenate([rb,ring[...,None]],2)),
            'logo_beam':out(light*center[...,None]),'logo_waves':out(light*sides[...,None]),'logo_edge':out(light*frame[...,None])}
    boxes={}
    for n,a in layers.items():
        b=bbox(a[...,3]>0 if a.shape[2]==4 else a.max(2)>3.5) if n!='logo_tile' else (0,0,1024,1024)
        boxes[n]=b; im=rgb(a[b[1]:b[3],b[0]:b[2]]); im.save(f'{nod}/{n}.webp',quality=93,method=6,alpha_quality=100,exact=False)
        print(n,b,im.size,os.path.getsize(f'{nod}/{n}.webp'))
    # икона: без стъклената рамка, защото телефонът сам изрязва своята форма
    k=0.90; q=np.clip(1-np.hypot(u*R/1024+0.45,v*R/1024+0.55)/1.9,0,1)[...,None]
    bg=np.array([15,18,25])+np.array([44,48,58])*q
    icon_l=light*((1-frame)*sm(3,14,light[...,0]-light[...,2]))[...,None]
    def place(a,fill): 
        n=int(H*k); r=np.stack([np.asarray(Image.fromarray(a[...,c]).resize((n,n),Image.LANCZOS)) for c in range(a.shape[2])],2); o=np.full((H,H,a.shape[2]),fill,np.float32); p=(H-n)//2; o[p:p+n,p:p+n]=r; return o
    pr=place(np.concatenate([rb*ring[...,None],ring[...,None]],2).astype(np.float32),0); pl=place(icon_l.astype(np.float32),0)
    icon=np.clip(bg*(1-pr[...,3:])+pr[...,:3]+pl,0,255); len(sys.argv)>2 and rgb(icon).save(sys.argv[2]+'/icon_full.png')
    for d,px in dict(mdpi=108,hdpi=162,xhdpi=216,xxhdpi=324,xxxhdpi=432).items():
        os.makedirs(f'{res}/mipmap-{d}',exist_ok=True); rgb(icon).resize((px,px),Image.LANCZOS).save(f'{res}/mipmap-{d}/ic_launcher_art.webp',quality=95,method=6)
    # начален екран на Android: 288dp платно, пръстенът е точно там, където започва анимацията (плочка 232dp)
    dp=3.0; side=round(232*1840/1518*dp); rg=out(np.concatenate([rb,ring[...,None]],2),size=side); can=Image.new('RGBA',(864,864)); p=(864-side)//2; can.paste(rgb(rg),(p,p)); can.save(f'{nod}/start_ring.webp',lossless=True); print('start',side,os.path.getsize(f'{nod}/start_ring.webp'))
    def sheet():
        S=sys.argv[2]+'/'; g=lambda a: rgb(np.clip(a[::3,::3],0,255)); w=683; s=Image.new('RGB',(w*3,w*2)); [s.paste(g(a),((i%3)*w,(i//3)*w)) for i,a in enumerate([base,light*center[...,None],light*sides[...,None],light*frame[...,None],base+light,icon])]; s.save(S+'sheet.png')
    if len(sys.argv)>2: sheet()
