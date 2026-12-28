"""Studio simulé : reçoit un vrai téléphone-caméra et garde son image. usage : faux_studio.py port dossier"""
import socket,struct,sys,time
s=socket.socket();s.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1);s.bind(('0.0.0.0',int(sys.argv[1])));s.listen(4);out=open(sys.argv[2]+'/camera.h264','wb');n={}
while True:
    c,_=s.accept();f=c.makefile('rb');e=b''
    while (l:=f.readline().strip()):e+=l+b'|'
    print(e.decode()[:160],flush=True)
    if b'4321' not in e:c.sendall(b'HTTP/1.1 403 non\r\n\r\n');c.close();continue
    c.sendall(b'HTTP/1.1 200 OK\r\n\r\n');c.sendall(bytes([2,0,3,40,1,0]));t=time.time();air=False
    try:
        while True:
            h=f.read(5)
            if len(h)<5:break
            k,l=struct.unpack('>BI',h);b=f.read(l);n[k]=n.get(k,0)+1
            if k==1:w,hh,a=struct.unpack('>HHI',b[:8]);out.write(b[8:]);print('config',w,hh,flush=True)
            if k==2:out.write(b[9:])
            if k==4:open(sys.argv[2]+'/vignette.jpg','wb').write(b)
            if not air and time.time()-t>4:c.sendall(bytes([1,1]));air=True
    except OSError:pass
    out.flush();print('recu',n,'en',round(time.time()-t,1),'s',flush=True)
