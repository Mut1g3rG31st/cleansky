# Builds assets/cleansky/reforges.json from the public NEU repo (MIT, Moulberry): reforge name -> reforge stone
# (or blacksmith). Usage:
#   python3 -I tools/build-reforges.py <NotEnoughUpdates-REPO dir> src/main/resources/assets/cleansky
# Download the repo yourself (only constants/ is needed); the mod never downloads anything.
import json, sys, os, re
neu, out = sys.argv[1], sys.argv[2]
items = {e['id']: e for e in json.load(open(os.path.join(out, 'skyblock-items.json')))}
data = {}
for name, r in json.load(open(os.path.join(neu, 'constants/reforges.json'))).items():
    n = r.get('reforgeName', name)
    data[n.lower().replace(' ', '_')] = {'n': n}
for sid, r in json.load(open(os.path.join(neu, 'constants/reforgestones.json'))).items():
    n = r.get('reforgeName')
    if not n:
        continue
    stone = items.get(sid, {}).get('n') or re.sub('_', ' ', sid).title()
    data[n.lower().replace(' ', '_')] = {'n': n, 's': stone}
json.dump(dict(sorted(data.items())), open(os.path.join(out, 'reforges.json'), 'w'), separators=(',', ':'), ensure_ascii=False)
print(len(data), 'reforges,', sum(1 for v in data.values() if 's' in v), 'with stone')
