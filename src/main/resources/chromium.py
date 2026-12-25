import json, os, sys, tempfile, subprocess, threading, queue, time, urllib.parse
from pathlib import Path

events=queue.Queue(256)
def inputs():
    try:
        for line in sys.stdin:
            events.put(json.loads(line))
    finally:
        events.put({'op':'quit'})

def launch(profile):
    import msvcrt
    roots=[os.environ.get(k,'') for k in ['ProgramFiles(x86)','ProgramFiles','LOCALAPPDATA']]
    paths=[Path(root)/path for path in ['Microsoft/Edge/Application/msedge.exe','Google/Chrome/Application/chrome.exe','Chromium/Application/chrome.exe'] for root in roots if root]
    exe=next((x for x in paths if x.is_file()),None)
    if not exe:
        raise RuntimeError('Install Microsoft Edge or Chrome for Windows.')
    a,b=os.pipe()
    c,d=os.pipe()
    for f in [a,d]:
        os.set_inheritable(f,True)
    handles=[msvcrt.get_osfhandle(f) for f in [a,d]]
    si=subprocess.STARTUPINFO()
    si.lpAttributeList={'handle_list':handles}
    args=[str(exe),'--headless=new','--no-first-run','--no-default-browser-check','--disable-sync','--disable-extensions','--mute-audio','--remote-debugging-pipe','--remote-debugging-io-pipes='+','.join(map(str,handles)),'--user-data-dir='+profile,'about:blank']
    p=subprocess.Popen(args,startupinfo=si,stdin=subprocess.DEVNULL,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    os.close(a)
    os.close(d)
    return p,b,c

class Chromium:
    def __init__(self,profile):
        self.p,self.write,self.read=launch(profile)
        self.buf=bytearray()
        self.id=0
        self.session=None
        self.url=''
    def send(self,method,**params):
        self.id+=1
        req=dict(id=self.id,method=method,params=params)
        if self.session and not method.startswith(('Browser.','Target.')):
            req['sessionId']=self.session
        data=json.dumps(req).encode()+b'\0'
        while data:
            data=data[os.write(self.write,data):]
        return self.id
    def receive(self):
        while True:
            start=0
            while True:
                split=self.buf.find(0,start)
                if split>=0:
                    break
                start=len(self.buf)
                chunk=os.read(self.read,65536)
                if not chunk:
                    raise RuntimeError('Chromium stopped')
                self.buf.extend(chunk)
                if len(self.buf)>16000000:
                    raise RuntimeError('Browser frame too large')
            msg=json.loads(self.buf[:split])
            del self.buf[:split+1]
            yield msg
    def call(self,method,**params):
        ident=self.send(method,**params)
        for msg in self.receive():
            if msg.get('id')==ident:
                if 'error' in msg:
                    raise RuntimeError(msg['error']['message'])
                return msg['result']
    def listen(self):
        try:
            for msg in self.receive():
                if msg.get('method') in ['Page.screencastFrame','Page.javascriptDialogOpening','Page.frameNavigated','Page.navigatedWithinDocument'] or msg.get('result',{}).get('entries'):
                    events.put({'op':'update','msg':msg})
        except (RuntimeError, OSError):
            pass
        finally:
            events.put({'op':'quit'})
    def update(self,msg):
        method=msg.get('method')
        args=msg.get('params',{})
        if method=='Page.screencastFrame':
            print(json.dumps(dict(frame=args['data'],url=self.url)),flush=True)
            self.send('Page.screencastFrameAck',sessionId=args['sessionId'])
        elif method=='Page.javascriptDialogOpening':
            self.send('Page.handleJavaScriptDialog',accept=False)
        elif method=='Page.frameNavigated' and 'parentId' not in args['frame']:
            self.url=args['frame']['url'][:2048]
            print(json.dumps(dict(url=self.url)),flush=True)
        elif method=='Page.navigatedWithinDocument':
            self.url=args['url'][:2048]
            print(json.dumps(dict(url=self.url)),flush=True)
        elif msg.get('result',{}).get('entries'):
            history=msg['result']
            i=history['currentIndex']
            if i>0:
                self.send('Page.navigateToHistoryEntry',entryId=history['entries'][i-1]['id'])
    def navigate(self,url):
        url=url.strip()
        if '://' not in url:
            url='https://'+url
        u=urllib.parse.urlsplit(url)
        if u.scheme not in ('http','https') or not u.hostname or u.username is not None:
            print(json.dumps(dict(error='Enter an HTTP or HTTPS address.')),flush=True)
            return
        self.send('Page.navigate',url=url)
    def event(self,e):
        op=e['op']
        if op=='go':
            self.navigate(e['url'])
        elif op=='back':
            self.send('Page.getNavigationHistory')
        elif op=='update':
            self.update(e['msg'])
        elif op=='reload':
            self.send('Page.reload')
        elif op=='size':
            self.send('Emulation.setDeviceMetricsOverride',width=e['w'],height=e['h'],deviceScaleFactor=1,mobile=False)
        elif op in ['click','move','wheel']:
            pos=dict(x=e['x'],y=e['y'])
            if op=='wheel':
                self.send('Input.dispatchMouseEvent',type='mouseWheel',deltaX=0,deltaY=-e['delta']*100,**pos)
            else:
                self.send('Input.dispatchMouseEvent',type='mouseMoved',**pos)
                if op=='click':
                    for kind in ['mousePressed','mouseReleased']:
                        self.send('Input.dispatchMouseEvent',type=kind,button='left',clickCount=1,**pos)
        elif op=='text':
            self.send('Input.insertText',text=e['text'])
        elif op=='key':
            key=e['key']
            props=dict(key=key,windowsVirtualKeyCode=e['vk'],modifiers=e['mods'])
            self.send('Input.dispatchKeyEvent',type='keyDown',text='\r' if key=='Enter' else '',**props)
            self.send('Input.dispatchKeyEvent',type='keyUp',**props)
    def run(self):
        target=self.call('Target.createTarget',url='about:blank')['targetId']
        self.session=self.call('Target.attachToTarget',targetId=target,flatten=True)['sessionId']
        self.call('Browser.setDownloadBehavior',behavior='deny')
        self.call('Page.enable')
        self.call('Page.bringToFront')
        threading.Thread(target=inputs,daemon=True).start()
        threading.Thread(target=self.listen,daemon=True).start()
        print('{"ready":true}',flush=True)
        while True:
            e=events.get()
            if e['op']=='quit':
                return
            if e['op']=='size':
                self.event(e)
                self.send('Page.startScreencast',format='png',maxWidth=e['w'],maxHeight=e['h'],everyNthFrame=1)
            else:
                self.event(e)
    def close(self):
        try:
            self.send('Browser.close')
            self.p.wait(timeout=3)
        except Exception:
            self.p.kill()
        os.close(self.read)
        os.close(self.write)

try:
    with tempfile.TemporaryDirectory(prefix='relay-web-',ignore_cleanup_errors=True) as profile:
        engine=Chromium(profile)
        try:
            engine.run()
        finally:
            engine.close()
except Exception as error:
    print(json.dumps(dict(error=str(error))),flush=True)


