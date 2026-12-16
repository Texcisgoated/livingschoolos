from pathlib import Path
import wave
import numpy as np

ROOT=Path(__file__).resolve().parent

def features(path):
    with wave.open(str(path),"rb") as f:
        rate=f.getframerate(); audio=np.frombuffer(f.readframes(f.getnframes()),dtype='<i2').astype(np.float32)/32768
    if f.getnchannels()!=1: raise ValueError(path)
    audio=np.interp(np.arange(0,len(audio),rate/16000),np.arange(len(audio)),audio)
    frame=400; hop=320
    if len(audio)<frame: return np.empty((0,12))
    chunks=np.lib.stride_tricks.sliding_window_view(audio,frame)[::hop]
    energy=np.sqrt(np.mean(chunks**2,axis=1))
    voiced=np.flatnonzero(energy>max(.008,energy.max()*.12))
    if not len(voiced):return np.empty((0,12))
    chunks=chunks[max(0,voiced[0]-2):min(len(chunks),voiced[-1]+3)]
    spectrum=np.abs(np.fft.rfft(chunks*np.hanning(frame),n=512))**2
    hz=np.linspace(0,8000,257)
    mel=lambda x:2595*np.log10(1+x/700)
    points=700*(10**(np.linspace(mel(80),mel(7600),22)/2595)-1)
    bank=[]
    for lo,mid,hi in zip(points[:-2],points[1:-1],points[2:]):
        bank.append(np.maximum(0,np.minimum((hz-lo)/(mid-lo),(hi-hz)/(hi-mid))))
    logs=np.log(np.maximum(1e-9,spectrum@np.array(bank).T))
    dct=np.cos(np.pi*(np.arange(12)[:,None])*(np.arange(20)[None,:]+.5)/20)
    coeff=logs@dct.T
    coeff=coeff[:,1:12]
    coeff=(coeff-coeff.mean(axis=0))/(coeff.std(axis=0)+1e-3)
    return coeff

def distance(a,b):
    m,n=len(a),len(b)
    if not m or not n or abs(m-n)>max(m,n)*.65:return 1e3
    prev=np.full(n+1,1e9);prev[0]=0
    for i in range(1,m+1):
        row=np.full(n+1,1e9)
        for j in range(max(1,int(i*n/m)-15),min(n+1,int(i*n/m)+16)):
            row[j]=np.mean((a[i-1]-b[j-1])**2)+min(prev[j],row[j-1],prev[j-1])
        prev=row
    return prev[n]/(m+n)

if __name__=='__main__':
    samples=[]
    for path in sorted((ROOT/'samples').glob('*.wav')):
        samples.append((path,features(path)))
    for path,feat in samples:
        others=[(distance(feat,x),p) for p,x in samples if p!=path]
        score,match=min(others,key=lambda x:x[0]); same=path.name.split('-')[:2]==match.name.split('-')[:2]
        print(path.name,'->',match.name,round(score,3),'OK' if same else 'WRONG')
    for path in sorted((ROOT/'responses').glob('*.wav')):
        feat=features(path);score,match=min(((distance(feat,x),p) for p,x in samples),key=lambda x:x[0])
        print('reply',path.name,'->',match.name,round(score,3))
