# Loopback-only simulation. No commands are executed or forwarded.
import re, socketserver, struct, time
class Device(socketserver.StreamRequestHandler):
    def send(self,name,a,b,body=b''):
        tag=int.from_bytes(name,'little')
        self.wfile.write(struct.pack('<6I',tag,a,b,len(body),sum(body),tag^0xffffffff)+body)
    def handle(self):
        self.connection.settimeout(75)
        attempt=self.server.count=self.server.count+1
        print('attempt',attempt,flush=True)
        try:
            while header:=self.rfile.read(24):
                name,a,b,n,_,_=struct.unpack('<4s5I',header)
                if n>65536:return
                data=self.rfile.read(n)
                if name==b'CNXN':
                    self.send(b'CNXN',0x01000000,4096,b'device::\0')
                if name!=b'OPEN':continue
                if attempt<=2:continue
                self.send(b'OKAY',a+100,a)
                token=re.search(rb'VAD_EXIT_[a-f0-9]+',data)[0]
                reply=b'Fixture'
                if b'current-user' in data:reply=b'0'
                if b'list packages' in data:reply=b'' if b' -d ' in data else b'package:android\npackage:com.example.demo'
                self.send(b'WRTE',a+100,a,reply+b'\r\n'+token+b'0\r\n')
                # Intentionally leave the stream open after the status line.
        except (OSError,ValueError):pass
class Server(socketserver.ThreadingTCPServer):
    count=0
    daemon_threads=True
with Server(('127.0.0.1',38493),Device) as server:
    end=time.time()+600
    server.timeout=1
    while time.time()<end:server.handle_request()
