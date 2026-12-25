import datetime, json, sys
for line in sys.stdin:
    msg=json.loads(line)
    if 'id' not in msg:
        continue
    method=msg['method']
    if method=='initialize':
        result=dict(protocolVersion='2025-06-18',capabilities=dict(tools={}),serverInfo=dict(name='clock',version='1.0'))
    elif method=='tools/list':
        result=dict(tools=[dict(name='local_time',description='Read current local date, time and time zone',inputSchema=dict(type='object',properties={},additionalProperties=False))])
    elif method=='tools/call' and msg['params']['name']=='local_time':
        result=dict(content=[dict(type='text',text=datetime.datetime.now().astimezone().isoformat())])
    else:
        print(json.dumps(dict(jsonrpc='2.0',id=msg['id'],error=dict(code=-32601,message='Unknown method'))),flush=True)
        continue
    print(json.dumps(dict(jsonrpc='2.0',id=msg['id'],result=result)),flush=True)
