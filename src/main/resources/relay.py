import json, sys, subprocess, http.client, re, contextlib

def send(obj):
    print(json.dumps(obj, ensure_ascii=True), flush=True)

def api(path, body=None):
    con=http.client.HTTPConnection('127.0.0.1', int(config['port']), timeout=180)
    try:
        con.request('GET' if body is None else 'POST','/api/'+path,None if body is None else json.dumps(body),{'Content-Type':'application/json'})
        data=json.loads(con.getresponse().read(4000000))
        if 'error' in data:
            raise ValueError(data['error'])
        return data
    finally:
        con.close()

class Server:
    def __init__(self, spec):
        self.n=0
        self.proc=subprocess.Popen([sys.executable if spec['command']=='@python' else spec['command'], *spec.get('args',[])],
            stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,encoding='utf-8')
    def close(self):
        self.proc.stdin.close()
        try:
            self.proc.wait(1)
        except subprocess.TimeoutExpired:
            self.proc.kill()
    def rpc(self,method,params,notify=False):
        self.n+=1
        req=dict(jsonrpc='2.0',method=method,params=params)
        if not notify:
            req['id']=self.n
        self.proc.stdin.write(json.dumps(req)+'\n')
        self.proc.stdin.flush()
        if notify:
            return
        while True:
            line=self.proc.stdout.readline(2000000)
            if not line:
                raise RuntimeError('MCP server disconnected during '+method)
            msg=json.loads(line)
            if 'method' in msg:
                if 'id' in msg:
                    reply=dict(jsonrpc='2.0',id=msg['id'],error=dict(code=-32601,message='Unsupported request'))
                    if msg['method']=='ping':
                        reply=dict(jsonrpc='2.0',id=msg['id'],result={})
                    self.proc.stdin.write(json.dumps(reply)+'\n')
                    self.proc.stdin.flush()
                continue
            if msg.get('id')==self.n:
                if 'error' in msg:
                    raise RuntimeError(str(msg['error']))
                return msg['result']
    def tools(self):
        info=self.rpc('initialize',dict(protocolVersion='2025-06-18',capabilities={},clientInfo=dict(name='relay',version='1.0')))
        if info['protocolVersion'] not in ['2024-11-05','2025-03-26','2025-06-18','2025-11-25']:
            raise ValueError('Unsupported MCP version '+info['protocolVersion'])
        self.rpc('notifications/initialized',{},True)
        params={}
        while True:
            page=self.rpc('tools/list',params)
            yield from page['tools']
            if not page.get('nextCursor'):
                return
            params={'cursor':page['nextCursor']}

def main():
    if req['action']=='models':
        send({'output':'Installed models\n'+'\n'.join(x['name'] for x in api('tags')['models'])})
        return
    with contextlib.ExitStack() as stack:
        routes={}
        tools=[]
        for name,spec in config.get('mcpServers',{}).items():
            server=Server(spec)
            stack.callback(server.close)
            for tool in server.tools():
                alias=re.sub('[^a-zA-Z0-9_-]','_',name+'__'+tool['name'])
                if alias in routes:
                    raise ValueError('Duplicate tool '+alias)
                routes[alias]=(server,tool['name'])
                tools.append(dict(type='function',function=dict(name=alias,description=tool.get('description',''),parameters=tool['inputSchema'])))
        if req['action']=='tools':
            send({'output':'MCP tools\n'+'\n'.join(t['function']['name']+'   '+t['function']['description'] for t in tools) if tools else 'No MCP servers configured.'})
            return
        model=req['model']
        if model.endswith((':cloud','-cloud')) or model not in [x['name'] for x in api('tags')['models'] if not x.get('remote_host') and not x.get('remote_model')]:
            raise ValueError('Select an installed local model. Use Models for exact tags.')
        messages=req['messages']
        start=len(messages)
        messages.append(dict(role='user',content=req['input']))
        for step in range(6):
            body=dict(model=model,messages=messages,stream=False,options=dict(num_predict=1200))
            if tools:
                body['tools']=tools
            msg=api('chat',body)['message']
            msg.pop('thinking',None)
            messages.append(msg)
            calls=msg.get('tool_calls')
            if not calls:
                send(dict(output=msg['content'] or '[Empty reply]',history=messages[start:]))
                return
            for call in calls:
                f=call['function']
                alias=f['name']
                server,key=routes[alias]
                args=f['arguments']
                if not isinstance(args,dict):
                    raise ValueError('Invalid tool arguments')
                summary=json.dumps(args,indent=2,ensure_ascii=True)
                if len(summary)>4000:
                    raise ValueError('Tool request too large to review')
                send(dict(approve=alias+'\n'+summary))
                if sys.stdin.readline().strip()!='allow':
                    send(dict(output='Tool declined. Chat stopped.'))
                    return
                result=server.rpc('tools/call',dict(name=key,arguments=args))
                content=json.dumps(result,ensure_ascii=False)[:8000]
                send(dict(log=alias+' returned '+content))
                messages.append(dict(role='tool',tool_name=alias,content=content))
        raise RuntimeError('Tool round limit reached')

try:
    req=json.loads(sys.stdin.readline())
    config=req['config']
    main()
except Exception as error:
    send(dict(output='Error: '+str(error)))
