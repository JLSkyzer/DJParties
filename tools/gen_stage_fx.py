from pathlib import Path
import math,random,wave,struct,sys
out=Path(sys.argv[1]) if len(sys.argv)>1 else Path("build/stage-fx")
out.mkdir(exist_ok=True)
sr=44100
rng=random.Random(23)
specs={'smoke':0.48,'spark':0.44,'water':0.35,'flame':0.28,'confetti':0.58}
for name,duration in specs.items():
    samples=[];lp=0;lp2=0;phase=0
    for i in range(int(sr*duration)):
        t=i/sr;noise=rng.uniform(-1,1);lp+=0.12*(noise-lp);lp2+=0.03*(noise-lp2)
        env=min(1,t/0.015)*min(1,(duration-t)/0.07)
        if name=='smoke':v=(noise-lp2)*0.45*env*(0.6+0.4*math.sin(math.pi*t/duration))
        elif name=='spark':v=(noise-lp)*0.55*env*(0.18+0.82*max(0,math.sin(t*2*math.pi*27))**8)
        elif name=='water':v=(noise-lp2)*0.25*env+0.12*math.sin(2*math.pi*(300*t+180*t*t))*env
        elif name=='flame':v=(lp2*1.6+0.2*noise)*env*math.exp(-t*3)
        else:
            burst=math.exp(-((t-0.035)/0.027)**2);paper=math.exp(-t*7)
            v=(noise-lp)*0.35*burst+0.18*noise*paper*env+0.25*math.sin(t*2*math.pi*72)*burst
        samples.append(int(max(-1,min(1,v))*26000))
    with wave.open(str(out/(name+'.wav')),'wb') as w:
        w.setnchannels(1);w.setsampwidth(2);w.setframerate(sr);w.writeframes(struct.pack('<'+'h'*len(samples),*samples))
print('Original synthesized samples:',','.join(specs))
