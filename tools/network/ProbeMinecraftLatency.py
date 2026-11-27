"""Read-only bounded status ping probe; never logs in or changes server state."""
import socket,struct,time,json,sys
def vi(n):
    b=bytearray()
    while True:
        v=n&127;n>>=7;b.append(v|(128 if n else 0))
        if not n:return bytes(b)
def packet(s):
    n=0
    for i in range(5):
        c=s.recv(1)
        if not c:raise EOFError()
        n|=(c[0]&127)<<(7*i)
        if c[0]<128:break
    assert n<2**20
    b=b''
    while len(b)<n:
        c=s.recv(n-len(b))
        if not c:raise EOFError()
        b+=c
    return b
def probe(host,count=25):
    rows=[]
    for i in range(count):
        row={'time_utc':time.time()}
        try:
            start=time.perf_counter()
            with socket.create_connection((host,25565),timeout=4) as s:
                row['connect_ms']=round((time.perf_counter()-start)*1000,2)
                h=host.encode();p=b'\0'+vi(767)+vi(len(h))+h+struct.pack('>H',25565)+b'\1'
                start=time.perf_counter();s.sendall(vi(len(p))+p+b'\1\0');packet(s)
                row['status_ms']=round((time.perf_counter()-start)*1000,2)
                start=time.perf_counter();s.sendall(b'\11\1'+struct.pack('>q',int(time.time()*1000)));packet(s)
                row['pong_ms']=round((time.perf_counter()-start)*1000,2)
        except Exception as e:row['error']=type(e).__name__
        rows.append(row)
        if i<count-1:time.sleep(.5)
    return {'host':host,'rows':rows}
if __name__=='__main__':print(json.dumps(probe(sys.argv[1] if len(sys.argv)>1 else '127.0.0.1')))
