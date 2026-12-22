# Builds src/main/resources/assets/cleansky/dungeons/prices.json (price snapshot for the Croesus profit display).
# The mod itself never downloads prices; run this by hand to refresh the snapshot, then rebuild the jar.
# Input: files saved from Hypixel's public API (no key needed):
#   bazaar.json  <- api.hypixel.net/v2/skyblock/bazaar
#   items.json   <- api.hypixel.net/v2/resources/skyblock/items
#   auctions/N.json <- api.hypixel.net/v2/skyblock/auctions?page=N (all pages)
# Usage: python3 -I tools/build-prices.py bazaar.json items.json auctions/ src/main/resources/assets/cleansky/dungeons/prices.json
# Bazaar items: instant-sell price; everything else: lowest BIN.
import base64, datetime, glob, gzip, json, os, re, sys

bazaar, items, auctions, out = sys.argv[1:5]
bz = json.load(open(bazaar))
prices = {}
for pid, p in bz['products'].items():
    v = p['quick_status']['sellPrice']
    prices[pid] = round(v, 1)  # 0 = nobody is buying right now

ID = re.compile(rb'\x08\x00\x02id\x00(.)([A-Z0-9_:]+)', re.S)
lbin = {}
for f in glob.glob(os.path.join(auctions, '*.json')):
    for a in json.load(open(f)).get('auctions', []):
        if not a.get('bin') or a.get('claimed'):
            continue
        raw = a['item_bytes']
        raw = raw['data'] if isinstance(raw, dict) else raw
        # the last id tag is the SkyBlock id in ExtraAttributes (vanilla ids are lower case / numeric)
        found = [m.group(2)[:m.group(1)[0]].decode() for m in ID.finditer(gzip.decompress(base64.b64decode(raw)))]
        if not found:
            continue
        sid = found[-1]
        if sid == 'PET':
            m = re.match(r'\[Lvl \d+\] (.+)', a['item_name'])
            if not m:
                continue
            sid = 'PET_' + re.sub(r'[^A-Z0-9 ]', '', m.group(1).upper()).strip().replace(' ', '_') + '_' + a['tier']
        lbin[sid] = min(lbin.get(sid, 1 << 60), a['starting_bid'])
for sid, v in lbin.items():
    prices.setdefault(sid, v)

names = {}
for i in json.load(open(items))['items']:
    if i['id'] in prices:
        n = re.sub('§.', '', i['name']).strip().lower()
        if n not in names or i['id'] < names[n] and names[n].startswith('STARRED_'):
            names[n] = i['id']
day = datetime.datetime.fromtimestamp(bz['lastUpdated'] / 1000).strftime('%d.%m.%Y')
json.dump({'date': day, 'prices': dict(sorted(prices.items())), 'names': dict(sorted(names.items()))},
          open(out, 'w'), ensure_ascii=False, separators=(',', ':'))
print(day, len(prices), 'prices', len(names), 'names', os.path.getsize(out), 'bytes')
