"""Deux téléphones-caméras simulés : parlent au studio le même langage que CamStream. usage : fausses_cameras.py port code"""
import socket,struct,subprocess,sys,threading,time,math,re
port,code=int(sys.argv[1]),sys.argv[2]
def h264(src,size):
    b=subprocess.run(f'ffmpeg -v error -f lavfi -i {src}=s={size}:r=30 -t 6 -c:v libx264 -profile:v baseline -preset veryfast -b:v 2500k -g 30 -bf 0 -pix_fmt yuv420p -x264-params aud=1:repeat-headers=1:slices=1 -f h264 -'.split(),capture_output=True).stdout
    au=[b'\0\0\0\1\x09'+x for x in b.split(b'\0\0\0\1\x09')[1:]]; n=[x for x in re.split(b'\0\0\0?\1',au[0]) if x]
    return au,[b'\0\0\0\1'+x for x in n if x[0]&31==7][0],[b'\0\0\0\1'+x for x in n if x[0]&31==8][0]
def cam(nom,src,taille,freq,duree):
    au,sps,pps=h264(src,taille);w,h=map(int,taille.split('x'))
    jpg=subprocess.run(f'ffmpeg -v error -f lavfi -i {src}=s=256x144 -frames:v 1 -f mjpeg -'.split(),capture_output=True).stdout
    s=socket.create_connection(('127.0.0.1',port));s.sendall(f'POST /cam HTTP/1.1\r\nX-Code: {code}\r\nX-Id: {nom.lower()}123456\r\nX-Nom: {nom}\r\n\r\n'.encode());r=s.recv(200);print(nom,r[:15],flush=True)
    if b' 200' not in r:return
    ordres=[]
    def lire():
        try:
            while (d:=s.recv(2)):ordres.append(tuple(d))
        except OSError:pass
    threading.Thread(target=lire,daemon=True).start();env=lambda t,b:s.sendall(struct.pack('>BI',t,len(b))+b);env(1,struct.pack('>HHI',w,h,len(sps))+sps+pps);t0=time.time();i=a=0
    try:
        while time.time()-t0<duree:
            if i%30==0:env(4,jpg)
            x=au[i%len(au)];env(2,struct.pack('>BQ',i%30==0,i*33333)+x);i+=1
            while a*1024/44100<i/30:env(3,b''.join(struct.pack('<h',int(9000*math.sin(2*math.pi*freq*(a*1024+k)/44100))) for k in range(1024)));a+=1
            time.sleep(max(0,t0+i/30-time.time()))
    except OSError as e:print(nom,'coupé',e)
    print(nom,'ordres',sorted(set(ordres)),'images',i,flush=True);s.close()
T=[threading.Thread(target=cam,args=a) for a in(('Tribune','testsrc2','1280x720',440,230),('Scene','smptehdbars','1280x720',880,75))]
[t.start() for t in T];[t.join() for t in T]
