# Builds collect.json (fairy souls, spider relics, Hoppity eggs), forge-times.json, sea-creatures.json, accessories.json, trophy names.
# Usage: python3 -I tools/build-collect-data.py <NotEnoughUpdates-REPO dir> <SkyHanni-REPO constants dir> src/main/resources/assets/cleansky
# Both repos are MIT, see THIRD_PARTY_DATA.md. Run after convert-skyblock-items.py and build-item-prices.py.
import glob, json, os, re, sys

neu, sh, out = sys.argv[1:4]
load = lambda *p: json.load(open(os.path.join(*p), encoding='utf-8'))
AREAS = {'hub': 'Hub', 'combat_1': "Spider's Den", 'crimson_isle': 'Crimson Isle', 'combat_3': 'The End', 'foraging_1': 'The Park',
         'foraging_2': 'Galatea', 'farming_1': 'The Farming Islands', 'mining_1': 'Gold Mine', 'mining_2': 'Deep Caverns',
         'mining_3': 'Dwarven Mines', 'winter': "Jerry's Workshop", 'dungeon_hub': 'Dungeon Hub', 'fishing_1': 'Backwater Bayou',
         'lotus_atoll': 'Lotus Atoll', 'foraging_3': 'Torrhus Canyon', 'safari': 'Safari'}
EGGS = {'THE_PARK': 'The Park', 'HUB': 'Hub', 'GOLD_MINES': 'Gold Mine', 'CRYSTAL_HOLLOWS': 'Crystal Hollows', 'DEEP_CAVERNS': 'Deep Caverns',
        'THE_FARMING_ISLANDS': 'The Farming Islands', 'THE_END': 'The End', 'DWARVEN_MINES': 'Dwarven Mines', 'SPIDER_DEN': "Spider's Den",
        'CRIMSON_ISLE': 'Crimson Isle', 'DUNGEON_HUB': 'Dungeon Hub', 'BACKWATER_BAYOU': 'Backwater Bayou', 'GALATEA': 'Galatea',
        'LOTUS_ATOLL': 'Lotus Atoll', 'TORRHUS_CANYON': 'Torrhus Canyon'}
pos = lambda s: [int(float(v)) for v in re.split('[,:]', s)]
souls = {AREAS[k]: [pos(p) for p in v] for k, v in load(neu, 'constants/fairy_souls.json').items() if k in AREAS}
relics = {"Spider's Den": [pos(n['Position']) for n in load(sh, 'island_graphs/SPIDER_DEN.json').values() if 'SPIDER_RELIC' in n.get('Tags', [])]}
eggs = {EGGS[k]: [pos(p) for p in v.values()] for k, v in load(sh, 'HoppityEggLocations.json')['apiEggLocations'].items()}
write = lambda n, d: json.dump(d, open(os.path.join(out, n), 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
write('collect.json', {'soul': souls, 'relic': relics, 'egg': eggs})

TIERS = ['COMMON', 'UNCOMMON', 'RARE', 'EPIC', 'LEGENDARY', 'MYTHIC']
conv = lambda i: 'PET_%s_%s' % (i.split(';')[0], TIERS[int(i.split(';')[1])]) if ';' in i else i
times = {}
for p in glob.glob(os.path.join(neu, 'items/*.json')):
    d = json.load(open(p, encoding='utf-8'))
    for r in d.get('recipes', []):
        if r.get('type') == 'forge' and r.get('duration'):
            times[conv(r.get('overrideOutputId') or d['internalname'])] = r['duration']
write('forge-times.json', times)

creatures = {}
for cat in load(sh, 'SeaCreatures.json').values():
    for name, c in cat['sea_creatures'].items():
        if c.get('chat_message'):
            creatures[re.sub('\u00a7.', '', c['chat_message'])] = [name, 1 if c.get('rare') else 0]
write('sea-creatures.json', creatures)

misc = load(neu, 'constants/misc.json')
items = [i for i in load(out, 'skyblock-items.json') if i.get('c') == 'ACCESSORY' and i['id'] not in misc['ignored_talisman']]
ids = {i['id'] for i in items}
write('accessories.json', {i['id']: [i.get('t', 'COMMON'), [u for u in misc['talisman_upgrades'].get(i['id'], []) if u in ids]] for i in items})
print({k: sum(map(len, v.values())) for k, v in (('souls', souls), ('relics', relics), ('eggs', eggs))}, len(times), len(creatures), len(items))
