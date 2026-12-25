from html.parser import HTMLParser
from urllib.parse import urlsplit,urljoin,quote
import sys, json, socket, ipaddress, http.client, re

class Reader(HTMLParser):
    def __init__(self):
        super().__init__()
        self.links=[]
        self.parts=[]
        self.skip=None
    def handle_starttag(self,tag,attrs):
        if self.skip:
            return
        if tag in ['style','script','svg','template','noscript']:
            self.skip=tag
        elif tag in ['p','br','li','h1','h2','h3','div','tr','article','section','pre']:
            self.parts.append('\n')
        elif tag=='a':
            link=urljoin(url,dict(attrs).get('href') or '')
            if link.startswith('https://') and len(link)<2048 and len(self.links)<300:
                self.links.append(link)
                self.parts.append(' ['+str(len(self.links))+'] ')
    def handle_endtag(self,tag):
        if tag==self.skip:
            self.skip=None
    def handle_data(self,data):
        if not self.skip:
            self.parts.append(re.sub(r'\s+',' ',data))

def connect(addr,timeout,*args):
    family,kind,proto,_,endpoint=socket.getaddrinfo(*addr,type=socket.SOCK_STREAM)[0]
    ip=ipaddress.ip_address(endpoint[0])
    if not ip.is_global or ip.is_multicast or getattr(ip,'ipv4_mapped',None):
        raise ValueError('Public websites only')
    sock=socket.socket(family,kind,proto)
    sock.settimeout(timeout)
    sock.connect(endpoint)
    return sock

try:
    url=json.loads(sys.stdin.readline())['input'].strip()
    if '://' not in url:
        url='https://'+url
    for _ in range(6):
        u=urlsplit(url)
        if u.scheme!='https' or u.username is not None or not u.hostname or u.port not in (None,443):
            raise ValueError('Use a public HTTPS address on port 443')
        con=http.client.HTTPSConnection(u.hostname,443,timeout=12)
        con._create_connection=connect
        con.request('GET',quote((u.path or '/')+('?' + u.query if u.query else ''),safe="/:?=&%+;,@!$'()*~-_"),headers={'User-Agent':'RelayReader/1.0','Accept':'text/html,text/plain'})
        r=con.getresponse()
        if r.status in (301,302,303,307,308):
            url=urljoin(url,r.getheader('Location'))
            con.close()
            continue
        if r.headers.get_content_type() not in ('text/plain','text/html'):
            raise ValueError('Only text or HTML pages are supported')
        text=r.read(1500000).decode(r.headers.get_content_charset() or 'utf-8','replace')
        reader=Reader()
        if r.headers.get_content_type()=='text/html':
            reader.feed(text)
            text=re.sub(r' *\n[ \n]*','\n',''.join(reader.parts)).strip()
        print(json.dumps(dict(output=str(r.status)+'  '+url+'\n\n'+text[:32000],links=reader.links,url=url)))
        break
    else:
        raise ValueError('Too many redirects')
except Exception as error:
    print(json.dumps(dict(output='Browser: '+str(error))))
