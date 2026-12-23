# Builds src/main/resources/assets/cleansky/item-prices.json (recipes, upgrade costs, NPC prices for the price tooltips).
# Contains no market prices; those are loaded live by the mod (features/prices/LivePrices).
# Usage: python3 -I tools/build-item-prices.py <unzipped NotEnoughUpdates-REPO dir> items.json bazaar.json src/main/resources/assets/cleansky/item-prices.json
#   items.json = saved copy of https://api.hypixel.net/v2/resources/skyblock/items (no key needed)
#   bazaar.json = saved copy of https://api.hypixel.net/v2/skyblock/bazaar (only for the highest level of each enchant)
# From the NEU repo (MIT): crafting and forge recipes, reforge stones, which enchants fit which item type. From Hypixel's list: names, star and gem slot costs, NPC prices.
# IDs are written the way the bazaar / LivePrices uses them: ENCHANTMENT_X_5, PET_TIGER_LEGENDARY, INK_SACK:3.
import glob, json, os, re, sys

neu, items_path, bazaar_path, out = sys.argv[1:5]
TIERS = ['COMMON', 'UNCOMMON', 'RARE', 'EPIC', 'LEGENDARY', 'MYTHIC']
raw = {}
for p in glob.glob(os.path.join(neu, 'items/*.json')):
    try:
        d = json.load(open(p))
        raw[d['internalname']] = d
    except Exception:
        pass
stocks = json.load(open(os.path.join(neu, 'constants/bazaarstocks.json')))
if isinstance(stocks, list):
    stocks = {s['id']: s['stock'] for s in stocks}
plain = lambda s: re.sub('\u00a7.', '', s)

def conv(i):
    if i == 'SKYBLOCK_COIN':
        return 'COIN'
    name = plain(raw.get(i, {}).get('displayname', ''))
    if ';' in i:
        base, lvl = i.rsplit(';', 1)
        if name.startswith('[Lvl') and lvl.isdigit() and int(lvl) < len(TIERS):
            pet = re.sub(r'[^A-Z0-9 ]', '', name[name.index(']') + 1:].upper()).strip().replace(' ', '_')
            return 'PET_%s_%s' % (pet, TIERS[int(lvl)])
        if name.startswith('Enchanted Book') or name == '':
            return 'ENCHANTMENT_%s_%s' % (base, lvl)
    if i in stocks:
        return stocks[i]
    return re.sub(r'-(\d+)$', r':\1', i)

def add(m, s):
    i, _, n = s.partition(':')
    n = float(n or 1)
    if i and n > 0:
        i = conv(i)
        m[i] = round(m.get(i, 0) + n, 3)

recipes = {}
for iid, d in raw.items():
    found = []
    if d.get('recipe'):
        found.append(d['recipe'])
    found += [r for r in d.get('recipes', []) if r.get('type') in ('crafting', 'forge')]
    for r in found:
        m = {}
        if r.get('type') == 'forge':
            for s in r['inputs']:
                add(m, s)
        else:
            for c in 'ABC':
                for n in '123':
                    if r.get(c + n):
                        add(m, r[c + n])
        rid = conv(r.get('overrideOutputId') or iid)
        if m and rid not in m:
            e = [int(float(r.get('count') or 1)), m] + ([1] if r.get('type') == 'forge' else [])
            if e not in recipes.setdefault(rid, []):
                recipes[rid].append(e)

def costs(l):
    m = {}
    for c in l:
        if c['type'] == 'ESSENCE':
            m['ESSENCE_' + c['essence_type']] = c['amount']
        elif c['type'] == 'ITEM':
            m[c['item_id']] = c.get('amount', 1)
        elif c['type'] == 'COINS':
            m['COIN'] = c['coins']
    return m

names, npc, stars, slots = {}, {}, {}, {}
for i in json.load(open(items_path))['items']:
    iid = i['id']
    n = re.sub('%%[a-z_]+%%', '', plain(i['name'])).strip().lower()
    if n and (n not in names or names[n].startswith('STARRED_')):
        names[n] = iid
    if i.get('npc_sell_price'):
        npc[iid] = i['npc_sell_price']
    if i.get('upgrade_costs'):
        stars[iid] = [costs(l if isinstance(l, list) else [l]) for l in i['upgrade_costs']]
    seen = {}
    for g in i.get('gemstone_slots') or []:
        t = g['slot_type']
        k = '%s_%d' % (t, seen.get(t, 0))
        seen[t] = seen.get(t, 0) + 1
        if g.get('costs'):
            slots.setdefault(iid, {})[k] = costs(g['costs'])
stones = {}
for s in json.load(open(os.path.join(neu, 'constants/reforgestones.json'))).values():
    stones[s['reforgeName'].lower().replace(' ', '_').replace("'", '').replace('-', '_')] = s['internalName']
levels = {}
for p in json.load(open(bazaar_path))['products']:
    m = re.match(r'ENCHANTMENT_(.+)_(\d+)$', p)
    if m and int(m.group(2)) > 0:
        k = m.group(1).replace('LOOTING_NEW', 'LOOTING')
        levels[k] = max(levels.get(k, 0), int(m.group(2)))
ench = json.load(open(os.path.join(neu, 'constants/enchants.json')))
fits = {t.replace(' ', '_'): [e.upper() for e in l if e.upper() in levels] for t, l in ench['enchants'].items()}
pools = [[e.upper() for e in p if e.upper() in levels] for p in ench['enchant_pools']]
json.dump({'enchants': fits, 'pools': [p for p in pools if len(p) > 1], 'levels': levels, 'names': names, 'npc': npc, 'recipes': recipes, 'stars': stars, 'slots': slots, 'stones': stones},
          open(out, 'w'), ensure_ascii=False, sort_keys=True, separators=(',', ':'))
print(len(recipes), 'recipes', len(names), 'names', len(npc), 'npc prices', len(stars), 'star costs', len(slots), 'slot costs',
      len(stones), 'stones', os.path.getsize(out), 'bytes')
