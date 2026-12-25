def read(port, field):
    return devices[str(port)][field]

def count(port, item=None):
    if item is None:
        return read(port, 'count')
    name=item if ':' in item else 'minecraft:'+item
    return read(port, 'items').get(name, 0)

def fluid(port, name=None):
    if name is None:
        return read(port, 'fluid')
    key=name if ':' in name else 'minecraft:'+name
    return read(port, 'fluids').get(key, 0)

def install(*lines):
    text='\n'.join(lines)
    if len(text)>4096 or not text.strip():
        raise ValueError('Provide 1 to 4096 characters of factory rules')
    with open(destination,'w',encoding='utf-8') as file:
        file.write(text)

def stop():
    with open(destination,'w',encoding='utf-8') as file:
        file.write(' ')

def show_vault(port=1, monitor=1):
    if type(port) is not int or not 1 <= port <= 16:
        raise ValueError('Choose a linked port from 1 to 16')
    if type(monitor) is not int or monitor < 1:
        raise ValueError('Monitor numbers start at 1')
    with open(destination,'w',encoding='utf-8') as file:
        file.write('@vault '+str(port)+' '+str(monitor))
