# Adds data from the public NEU repo (MIT, Moulberry) and SkyHanni repo (MIT, hannibal2) to CleanSky's resources.
# Run AFTER convert-skyblock-items.py. Usage:
#   python3 -I tools/build-repo-data.py <unzipped NotEnoughUpdates-REPO dir> <SkyHanni constants dir> src/main/resources/assets/cleansky
# Download the repos yourself (github.com/NotEnoughUpdates/NotEnoughUpdates-REPO, github.com/SkyHanniStudios/SkyHanni-REPO);
# the mod never downloads anything.
import json, sys, glob, os, re
neu, sh, out = sys.argv[1], sys.argv[2], sys.argv[3]
PUA = re.compile('[\ue000-\uf8ff]')
def clean(s):
    return PUA.sub('', s).replace('  ', ' ')
areas = json.load(open(os.path.join(neu, 'constants/islands.json')))['area_names']
items_path = os.path.join(out, 'skyblock-items.json')
items = json.load(open(items_path))
by_id = {e['id']: e for e in items}
skin_re = re.compile(r'Value:"([^"]+)"')
npcs = []
for p in sorted(glob.glob(os.path.join(neu, 'items/*.json'))):
    try:
        d = json.load(open(p))
    except Exception:
        continue
    iid = d.get('internalname', '')
    lore = d.get('lore')
    if isinstance(lore, list) and iid in by_id and any(l.strip() for l in lore):
        by_id[iid]['l'] = [clean(l) for l in lore]
        by_id[iid]['neu'] = 1
    if iid.endswith('_NPC') and 'x' in d and d.get('island'):
        name = re.sub('\u00a7.', '', d.get('displayname', '')).replace('(NPC)', '').strip()
        m = skin_re.search(d.get('nbttag', ''))
        npc = {'id': iid, 'n': name, 'island': areas.get(d['island'], d['island']), 'x': d['x'], 'y': d['y'], 'z': d['z']}
        if m: npc['s'] = m.group(1)
        npcs.append(npc)
json.dump(items, open(items_path, 'w'), separators=(',', ':'), ensure_ascii=False)
json.dump(sorted(npcs, key=lambda n: n['n'].lower()), open(os.path.join(out, 'npcs.json'), 'w'), separators=(',', ':'), ensure_ascii=False)
lv = json.load(open(os.path.join(neu, 'constants/leveling.json')))
keep = {k: lv[k] for k in ('leveling_xp', 'leveling_caps', 'runecrafting_xp', 'slayer_xp', 'catacombs', 'social', 'HOTM')}
json.dump(keep, open(os.path.join(out, 'leveling.json'), 'w'), separators=(',', ':'))
pets = json.load(open(os.path.join(neu, 'constants/pets.json')))
pet_skins = {}
for p in glob.glob(os.path.join(neu, 'items/*;*.json')):
    base = os.path.basename(p)[:-5].split(';')[0]
    if base in pet_skins:
        continue
    try:
        m = skin_re.search(json.load(open(p)).get('nbttag', ''))
    except Exception:
        m = None
    if m:
        pet_skins[base] = m.group(1)
json.dump({'pet_rarity_offset': pets['pet_rarity_offset'], 'pet_levels': pets['pet_levels'],
           'custom_pet_leveling': pets.get('custom_pet_leveling', {}), 'names': pets.get('id_to_display_name', {}),
           'skins': pet_skins}, open(os.path.join(out, 'pets.json'), 'w'), separators=(',', ':'))
for f in ('CrimsonIsleReputation', 'RescueMissionWaypoints'):
    json.dump(json.load(open(os.path.join(sh, f + '.json'))), open(os.path.join(out, 'crimson', f + '.json'), 'w'), separators=(',', ':'))
print(len(npcs), 'npcs;', sum(1 for e in items if e.get('neu')), 'items with NEU lore')
