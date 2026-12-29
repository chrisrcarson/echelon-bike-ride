"""Small disassembler for Android .dex files (up to format 039). Standard library only.

Usage: python3 dex_disasm.py OUTPUT_DIR classes.dex [classes2.dex ...]
"""
import sys,struct
from multiprocessing import Pool
F={}
def s(r,f):
    for o in r:F[o]=f
R=range
s([0,0xe],'10x');s([1,4,7]+[0x21]+list(R(0x7b,0x90))+list(R(0xb0,0xd0)),'12x');s([2,5,8],'22x');s([3,6,9],'32x')
s(list(R(0xa,0xe))+[0xf,0x10,0x11,0x1d,0x1e,0x27],'11x');s([0x12],'11n');s([0x13,0x16],'21s');s([0x14,0x17],'31i');s([0x15,0x19],'21h');s([0x18],'51l')
s([0x1a],'21S');s([0x1b],'31S');s([0x1c,0x1f,0x22],'21T');s([0x20,0x23],'22T');s([0x24],'35T');s([0x25],'3rT');s([0x26,0x2b,0x2c],'31t');s([0x28],'10t');s([0x29],'20t');s([0x2a],'30t')
s(list(R(0x2d,0x32))+list(R(0x44,0x52))+list(R(0x90,0xb0)),'23x');s(R(0x32,0x38),'22t');s(R(0x38,0x3e),'21t');s(R(0x52,0x60),'22F');s(R(0x60,0x6e),'21F');s(R(0x6e,0x73),'35M');s(R(0x74,0x79),'3rM');s(R(0xd0,0xd8),'22s');s(R(0xd8,0xe3),'22b')
s([0xfa],'45M');s([0xfb],'4rM');s([0xfc],'35C');s([0xfd],'3rC');s([0xfe,0xff],'21C')
N={0:'nop',0xa:'move-result',0xb:'move-result-wide',0xc:'move-result-obj',0xe:'return-void',0xf:'return',0x11:'return-obj',0x1a:'const-string',0x1c:'const-class',0x1f:'check-cast',0x20:'instance-of',0x21:'array-len',0x22:'new-instance',0x23:'new-array',0x24:'filled-array',0x26:'fill-array-data',0x27:'throw',0x28:'goto',0x29:'goto',0x2b:'packed-switch',0x2c:'sparse-switch',0x32:'if-eq',0x33:'if-ne',0x34:'if-lt',0x35:'if-ge',0x36:'if-gt',0x37:'if-le',0x38:'if-eqz',0x39:'if-nez',0x3a:'if-ltz',0x3b:'if-gez',0x3c:'if-gtz',0x3d:'if-lez',0x48:'aget-byte',0x4f:'aput-byte',0x8d:'int-to-byte',0xd5:'and-lit16',0xdd:'and-lit8',0xd8:'add-lit8',0xda:'mul-lit8',0xe0:'shl-lit8',0x90:'add',0x91:'sub',0x92:'mul',0xb0:'add2',0xb1:'sub2',0xb6:'or2',0x96:'or'}
for i in R(0x12,0x1a):N[i]='const'
for i in R(0x52,0x59):N[i]='iget'
for i in R(0x59,0x60):N[i]='iput'
for i in R(0x60,0x67):N[i]='sget'
for i in R(0x67,0x6e):N[i]='sput'
for i in list(R(0x6e,0x73))+list(R(0x74,0x79)):N[i]='invoke'
def sx(v,b):return v-(1<<b) if v>>(b-1)&1 else v
def run(p):
    d=open(p,'rb').read();u4=lambda o:struct.unpack_from('<I',d,o)[0];u2=lambda o:struct.unpack_from('<H',d,o)[0]
    def ul(o):
        r=h=0
        while 1:
            b=d[o];o+=1;r|=(b&127)<<h;h+=7
            if b<128:return r,o
    sn,so,tn,to,pn,po,fn,fo,mn,mo,cn,co=struct.unpack_from('<12I',d,0x38)
    S=[]
    for i in R(sn):
        _,o=ul(u4(so+4*i));S.append(d[o:d.index(b'\0',o)].decode('utf8','replace').replace('\n','\\n'))
    T=[S[u4(to+4*i)] for i in R(tn)]
    def pr(i):
        o=u4(po+12*i+8);return '('+''.join(T[u2(o+4+2*k)] for k in R(u4(o)))+')'+T[u4(po+12*i+4)] if o else '()'+T[u4(po+12*i+4)]
    P=[pr(i) for i in R(pn)]
    FL=[T[u2(fo+8*i)]+'.'+S[u4(fo+8*i+4)]+':'+T[u2(fo+8*i+2)] for i in R(fn)]
    M=[T[u2(mo+8*i)]+'.'+S[u4(mo+8*i+4)]+P[u2(mo+8*i+2)] for i in R(mn)]
    K={'S':S,'T':T,'F':FL,'M':M}
    ref=lambda k,i:repr(S[i]) if k=='S' else K[k][i] if k in K and i<len(K[k]) else '#%d'%i
    out=open(sys.argv[1]+'/'+p.split('/')[-1]+'.txt','w')
    def code(o):
        n=u4(o+12);b=o+16;pc=0;end=n
        while pc<end:
            a=b+2*pc;w=u2(a);op=w&255;A=w>>8;f=F.get(op)
            if w in(0x100,0x200,0x300):
                c=u2(a+2)
                if w==0x300:
                    k=u4(a+4);out.write('  %04x array %s\n'%(pc,d[a+8:a+8+c*k][:400].hex(' ',c) if c*k else ''));pc+=(c*k+1)//2+4
                elif w==0x100:out.write('  %04x pswitch first=%d rel=%s\n'%(pc,sx(u4(a+4),32),[hex(sx(u4(a+8+4*i),32)) for i in R(c)]));pc+=c*2+4
                else:out.write('  %04x sswitch %s\n'%(pc,[(hex(u4(a+4+4*i)),hex(sx(u4(a+4+4*c+4*i),32))) for i in R(c)]));pc+=c*4+2
                continue
            if not f:out.write('  %04x ?? %02x\n'%(pc,op));pc+=1;continue
            L=int(f[0]);x=f[2];l=A&15;h=A>>4;w1=u2(a+2) if L>1 else 0
            if f in('35T','35M','35C','45M'):
                g=u2(a+4);r=[g&15,g>>4&15,g>>8&15,g>>12,l][:h];t='{%s} %s'%(','.join('v%d'%i for i in r),ref(x,w1))
            elif f[1]=='r':t='{v%d..+%d} %s'%(u2(a+4),A,ref(x,w1))
            elif f in('21S','21T','21F','21C'):t='v%d %s'%(A,ref(x,w1))
            elif f=='31S':t='v%d %r'%(A,S[u4(a+2)])
            elif f in('22T','22F'):t='v%d,v%d %s'%(l,h,ref(x,w1))
            elif f=='12x':t='v%d,v%d'%(l,h)
            elif f=='11x':t='v%d'%A
            elif f=='11n':t='v%d #%d'%(l,sx(h,4))
            elif f=='21s':t='v%d #%d'%(A,sx(w1,16))
            elif f=='21h':t='v%d #%x<<'%(A,w1)
            elif f=='31i':t='v%d #0x%x'%(A,u4(a+2))
            elif f=='31t':t='v%d ->%04x'%(A,pc+sx(u4(a+2),32))
            elif f=='10t':t='->%04x'%(pc+sx(A,8))
            elif f=='20t':t='->%04x'%(pc+sx(w1,16))
            elif f=='21t':t='v%d ->%04x'%(A,pc+sx(w1,16))
            elif f=='22t':t='v%d,v%d ->%04x'%(l,h,pc+sx(w1,16))
            elif f=='23x':t='v%d,v%d,v%d'%(A,w1&255,w1>>8)
            elif f=='22b':t='v%d,v%d #%d'%(A,w1&255,sx(w1>>8,8))
            elif f=='22s':t='v%d,v%d #%d'%(l,h,sx(w1,16))
            else:t=d[a:a+2*L].hex()
            out.write('  %04x %s %s\n'%(pc,N.get(op,'op%02x'%op),t));pc+=L
    for i in R(cn):
        c=co+32*i;o=u4(c+24);sup=u4(c+8)
        out.write('\nCLASS %s extends %s\n'%(T[u4(c)],T[sup] if sup<tn else '-'))
        if not o:continue
        z=[]
        for _ in R(4):v,o=ul(o);z.append(v)
        for q in z[:2]:
            for _ in R(q):_,o=ul(o);_,o=ul(o)
        for q in z[2:]:
            m=0
            for _ in R(q):
                v,o=ul(o);m+=v;_,o=ul(o);k,o=ul(o);out.write(' METHOD %s\n'%M[m])
                if k:code(k)
    out.close()
if __name__=='__main__':
    with Pool(3) as p:p.map(run,sys.argv[2:])
