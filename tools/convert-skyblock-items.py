# Builds src/main/resources/assets/cleansky/skyblock-items.json from Hypixel's public item list.
# Usage: python3 -I tools/convert-skyblock-items.py items.json modern-item-ids.txt src/main/resources/assets/cleansky/skyblock-items.json
# items.json = saved copy of https://api.hypixel.net/v2/resources/skyblock/items (download it yourself; the mod never does).
# modern-item-ids.txt = item ids of the Minecraft jar (assets/minecraft/items/*.json names), one per line.
import json, sys, ast
src, modern_txt, out = sys.argv[1], sys.argv[2], sys.argv[3]
modern = set(open(modern_txt).read().split())
items = json.load(open(src))['items']
COLORS = ['white','orange','magenta','light_blue','yellow','lime','pink','gray','light_gray','cyan','purple','blue','brown','green','red','black']
DYE = ['ink_sac','red_dye','green_dye','cocoa_beans','lapis_lazuli','purple_dye','cyan_dye','light_gray_dye','gray_dye','pink_dye','lime_dye','yellow_dye','light_blue_dye','magenta_dye','orange_dye','bone_meal']
FISH = ['cod','salmon','tropical_fish','pufferfish']
LOGS = ['oak_log','spruce_log','birch_log','jungle_log']; LOGS2 = ['acacia_log','dark_oak_log']
PLANKS = ['oak_planks','spruce_planks','birch_planks','jungle_planks','acacia_planks','dark_oak_planks']
FLOWERS = ['poppy','blue_orchid','allium','azure_bluet','red_tulip','orange_tulip','white_tulip','pink_tulip','oxeye_daisy']
PLANTS = ['sunflower','lilac','tall_grass','large_fern','rose_bush','peony']
SAPLINGS = ['oak_sapling','spruce_sapling','birch_sapling','jungle_sapling','acacia_sapling','dark_oak_sapling']
LEAVES = ['oak_leaves','spruce_leaves','birch_leaves','jungle_leaves']
SIMPLE = {
 'SKULL_ITEM':'player_head','INK_SACK':None,'RAW_FISH':None,'COOKED_FISH':None,'WOOL':None,'STAINED_CLAY':None,
 'STAINED_GLASS':None,'STAINED_GLASS_PANE':None,'CARPET':None,'LOG':None,'LOG_2':None,'WOOD':None,'RED_ROSE':None,
 'DOUBLE_PLANT':None,'SAPLING':None,'LEAVES':None,'LEAVES_2':None,
 'GOLD_SWORD':'golden_sword','GOLD_AXE':'golden_axe','GOLD_PICKAXE':'golden_pickaxe','GOLD_HOE':'golden_hoe','GOLD_SPADE':'golden_shovel',
 'GOLD_HELMET':'golden_helmet','GOLD_CHESTPLATE':'golden_chestplate','GOLD_LEGGINGS':'golden_leggings','GOLD_BOOTS':'golden_boots',
 'WOOD_SWORD':'wooden_sword','WOOD_AXE':'wooden_axe','WOOD_PICKAXE':'wooden_pickaxe','WOOD_HOE':'wooden_hoe','WOOD_SPADE':'wooden_shovel',
 'DIAMOND_SPADE':'diamond_shovel','IRON_SPADE':'iron_shovel','STONE_SPADE':'stone_shovel','COPPER_SPADE':'copper_shovel',
 'EMPTY_MAP':'map','MAP':'filled_map','WATCH':'clock','SULPHUR':'gunpowder','SNOW_BALL':'snowball','EXP_BOTTLE':'experience_bottle',
 'CARROT_ITEM':'carrot','POTATO_ITEM':'potato','NETHER_STALK':'nether_wart','SEEDS':'wheat_seeds','MELON':'melon_slice','MELON_BLOCK':'melon',
 'SPECKLED_MELON':'glistering_melon_slice','RAW_BEEF':'beef','RAW_CHICKEN':'chicken','PORK':'porkchop','GRILLED_PORK':'cooked_porkchop',
 'MUSHROOM_SOUP':'mushroom_stew','HARD_CLAY':'terracotta','ENDER_STONE':'end_stone','MYCEL':'mycelium','WEB':'cobweb','WATER_LILY':'lily_pad',
 'LONG_GRASS':'short_grass','YELLOW_FLOWER':'dandelion','THIN_GLASS':'glass_pane','IRON_FENCE':'iron_bars','FENCE':'oak_fence',
 'FENCE_GATE':'oak_fence_gate','NETHER_FENCE':'nether_brick_fence','WOOD_STAIRS':'oak_stairs','SMOOTH_STAIRS':'stone_brick_stairs',
 'SMOOTH_BRICK':'stone_bricks','BIRCH_WOOD_STAIRS':'birch_stairs','SPRUCE_WOOD_STAIRS':'spruce_stairs','JUNGLE_WOOD_STAIRS':'jungle_stairs',
 'COBBLE_WALL':'cobblestone_wall','STEP':'stone_slab','WOOD_STEP':'oak_slab','WORKBENCH':'crafting_table','ENCHANTMENT_TABLE':'enchanting_table',
 'BOOK_AND_QUILL':'writable_book','BREWING_STAND_ITEM':'brewing_stand','CAULDRON_ITEM':'cauldron','FLOWER_POT_ITEM':'flower_pot',
 'ENDER_PORTAL_FRAME':'end_portal_frame','EYE_OF_ENDER':'ender_eye','MOB_SPAWNER':'spawner','MONSTER_EGG':'pig_spawn_egg',
 'PISTON_BASE':'piston','PISTON_STICKY_BASE':'sticky_piston','REDSTONE_LAMP_OFF':'redstone_lamp','REDSTONE_TORCH_ON':'redstone_torch',
 'DIODE':'repeater','REDSTONE_COMPARATOR':'comparator','RAILS':'rail','TRAP_DOOR':'oak_trapdoor','WOOD_DOOR':'oak_door','IRON_DOOR':'iron_door',
 'ACACIA_DOOR_ITEM':'acacia_door','BIRCH_DOOR_ITEM':'birch_door','DARK_OAK_DOOR_ITEM':'dark_oak_door','JUNGLE_DOOR_ITEM':'jungle_door',
 'SPRUCE_DOOR_ITEM':'spruce_door','WOOD_BUTTON':'oak_button','WOOD_PLATE':'oak_pressure_plate','STONE_PLATE':'stone_pressure_plate',
 'GOLD_PLATE':'light_weighted_pressure_plate','IRON_PLATE':'heavy_weighted_pressure_plate','GOLD_RECORD':'music_disc_13',
 'GREEN_RECORD':'music_disc_cat','RECORD_3':'music_disc_blocks','RECORD_4':'music_disc_chirp','RECORD_5':'music_disc_far',
 'RECORD_6':'music_disc_mall','RECORD_7':'music_disc_mellohi','RECORD_8':'music_disc_stal','RECORD_9':'music_disc_strad',
 'RECORD_10':'music_disc_ward','RECORD_11':'music_disc_11','RECORD_12':'music_disc_wait','CARROT_STICK':'carrot_on_a_stick',
 'LEASH':'lead','FIREWORK':'firework_rocket','FIREWORK_CHARGE':'firework_star','EXPLOSIVE_MINECART':'tnt_minecart',
 'POWERED_MINECART':'furnace_minecart','STORAGE_MINECART':'chest_minecart','IRON_BARDING':'iron_horse_armor','GOLD_BARDING':'golden_horse_armor',
 'DIAMOND_BARDING':'diamond_horse_armor','COMMAND':'command_block','HUGE_MUSHROOM_1':'brown_mushroom_block','HUGE_MUSHROOM_2':'red_mushroom_block',
 'NETHER_BRICK':'nether_bricks','NETHER_BRICK_ITEM':'nether_brick','CLAY_BRICK':'brick','BRICK':'bricks','QUARTZ_ORE':'nether_quartz_ore',
 'BED':'red_bed','BANNER':'white_banner','SIGN':'oak_sign','BOAT':'oak_boat','GRASS':'grass_block','SKULL':'skeleton_skull','POTION':'potion',
}

STAT_NAMES = {'DAMAGE':('Damage','c',''),'STRENGTH':('Strength','c',''),'CRITICAL_CHANCE':('Crit Chance','c','%'),
 'CRITICAL_DAMAGE':('Crit Damage','c','%'),'ATTACK_SPEED':('Bonus Attack Speed','c','%'),'FEROCITY':('Ferocity','c',''),
 'SWING_RANGE':('Swing Range','c',''),'HEALTH':('Health','a',''),'DEFENSE':('Defense','a',''),'TRUE_DEFENSE':('True Defense','a',''),
 'WALK_SPEED':('Speed','a',''),'INTELLIGENCE':('Intelligence','a',''),'MAGIC_FIND':('Magic Find','a',''),'PET_LUCK':('Pet Luck','a',''),
 'SEA_CREATURE_CHANCE':('Sea Creature Chance','a','%'),'FISHING_SPEED':('Fishing Speed','a',''),'MINING_SPEED':('Mining Speed','a',''),
 'MINING_FORTUNE':('Mining Fortune','a',''),'FARMING_FORTUNE':('Farming Fortune','a',''),'FORAGING_FORTUNE':('Foraging Fortune','a',''),
 'BREAKING_POWER':('Breaking Power','2',''),'HEALTH_REGENERATION':('Health Regen','a',''),'ABILITY_DAMAGE_PERCENT':('Ability Damage','c','%'),
 'WEAPON_ABILITY_DAMAGE':('Ability Damage','c',''),'HEAT_RESISTANCE':('Heat Resistance','a',''),'FEAR':('Fear','a',''),
 'MENDING':('Vitality','a',''),'VITALITY':('Vitality','a',''),'TROPHY_FISH_CHANCE':('Trophy Fish Chance','a','%'),
 'TREASURE_CHANCE':('Treasure Chance','a','%'),'BONUS_PEST_CHANCE':('Bonus Pest Chance','a','%'),'SWEEP':('Sweep','a',''),
 'RIFT_TIME':('Rift Time','a',''),'RIFT_INTELLIGENCE':('Intelligence','a',''),'RIFT_HEALTH':('Health','a',''),
 'RIFT_WALK_SPEED':('Speed','a',''),'RIFT_MANA_REGEN':('Mana Regen','a','%'),'PRESSURE_RESISTANCE':('Pressure Resistance','a',''),
 'RESPIRATION':('Respiration','a',''),'BLOCK_FORTUNE':('Block Fortune','a','')}
MC = {'black':'0','dark_blue':'1','dark_green':'2','dark_aqua':'3','dark_red':'4','dark_purple':'5','gold':'6','gray':'7',
 'dark_gray':'8','blue':'9','green':'a','aqua':'b','red':'c','light_purple':'d','yellow':'e','white':'f','obfuscated':'k',
 'bold':'l','strikethrough':'m','underline':'n','italic':'o','reset':'r'}
import re, textwrap
def fmt(text):
    return re.sub(r'%%([a-z_]+)%%', lambda m: '\u00a7' + MC.get(m.group(1), 'r'), text)
def lore(i):
    out = []
    stats = i.get('stats') or {}
    for k, v in stats.items():
        n = STAT_NAMES.get(k.upper())
        if not n or not isinstance(v, (int, float)): continue
        val = int(v) if float(v).is_integer() else v
        out.append('\u00a77%s: \u00a7%s%s%s%s' % (n[0], n[1], '+' if v >= 0 else '', val, n[2]))
    gems = i.get('gemstone_slots') or []
    if gems:
        out.append(' '.join('\u00a78[\u00a77' + g.get('slot_type', '?').title() + '\u00a78]' for g in gems))
    if i.get('description'):
        if out: out.append('')
        for para in str(i['description']).split('\n'):
            plain_len = 40
            m = re.match(r'((?:%%[a-z_]+%%)*)(.*)', para)
            col = fmt(m.group(1)) if m.group(1) else '\u00a77'
            wrapped = textwrap.wrap(m.group(2), plain_len) or ['']
            out.extend(col + fmt(w) for w in wrapped)
    reqs = i.get('requirements') or []
    for r in reqs:
        t = r.get('type')
        if t == 'DUNGEON_TIER': out.append('\u00a74\u2763 Requires \u00a7aThe Catacombs Floor %s Completion' % r.get('tier'))
        elif t == 'SKILL': out.append('\u00a74\u2763 Requires \u00a7a%s Skill %s' % (str(r.get('skill','')).title(), r.get('level')))
        elif t == 'SLAYER': out.append('\u00a74\u2763 Requires \u00a75%s Slayer %s' % (str(r.get('slayer_boss_type','')).title(), r.get('level')))
    if i.get('dungeon_item'):
        out.append('\u00a78This item can be reforged!' if False else '')
    while out and out[-1] == '': out.pop()
    return out

def icon(i):
    m = i['material']; d = int(i.get('durability', 0) or 0)
    model = i.get('item_model', '')
    if model.startswith('minecraft:') and model[10:] in modern and m != 'SKULL_ITEM':
        return model[10:]
    if m == 'SKULL_ITEM':
        if i.get('skin'): return 'player_head'
        return ['skeleton_skull','wither_skeleton_skull','zombie_head','player_head','creeper_head'][min(d,4)]
    if m in ('WOOL','STAINED_CLAY','STAINED_GLASS','STAINED_GLASS_PANE','CARPET'):
        suf = {'WOOL':'wool','STAINED_CLAY':'terracotta','STAINED_GLASS':'stained_glass','STAINED_GLASS_PANE':'stained_glass_pane','CARPET':'carpet'}[m]
        return COLORS[d % 16] + '_' + suf
    if m == 'INK_SACK': return DYE[d % 16]
    if m in ('RAW_FISH','COOKED_FISH'):
        f = FISH[d % 4]; return ('cooked_' + f) if m == 'COOKED_FISH' and f in ('cod','salmon') else f
    if m == 'LOG': return LOGS[d % 4]
    if m == 'LOG_2': return LOGS2[d % 2]
    if m == 'WOOD': return PLANKS[d % 6]
    if m == 'RED_ROSE': return FLOWERS[d % 9]
    if m == 'DOUBLE_PLANT': return PLANTS[d % 6]
    if m == 'SAPLING': return SAPLINGS[d % 6]
    if m == 'LEAVES': return LEAVES[d % 4]
    if m == 'LEAVES_2': return ['acacia_leaves','dark_oak_leaves'][d % 2]
    if m == 'GOLDEN_APPLE': return 'enchanted_golden_apple' if d == 1 else 'golden_apple'
    if m == 'COAL' and d == 1: return 'charcoal'
    if m == 'SAND' and d == 1: return 'red_sand'
    if m == 'SPONGE' and d == 1: return 'wet_sponge'
    if m == 'PRISMARINE': return ['prismarine','prismarine_bricks','dark_prismarine'][d % 3]
    if m == 'QUARTZ_BLOCK': return ['quartz_block','chiseled_quartz_block','quartz_pillar'][d % 3]
    if m == 'SANDSTONE': return ['sandstone','chiseled_sandstone','cut_sandstone'][d % 3]
    if m == 'STONE': return ['stone','granite','polished_granite','diorite','polished_diorite','andesite','polished_andesite'][d % 7]
    if m == 'DIRT': return ['dirt','coarse_dirt','podzol'][d % 3]
    s = SIMPLE.get(m)
    if s: return s
    low = m.lower()
    return low if low in modern else 'paper'
out_items = []
missing = {}
for i in items:
    ic = icon(i)
    if ic not in modern:
        missing[i['material']] = ic; ic = 'paper'
    e = {'id': i['id'], 'n': i['name'], 'i': ic}
    if i.get('tier'): e['t'] = i['tier']
    if i.get('category'): e['c'] = i['category']
    sk = i.get('skin')
    if isinstance(sk, str):
        try: sk = ast.literal_eval(sk)
        except Exception: sk = None
    if isinstance(sk, dict) and sk.get('value') and ic == 'player_head': e['s'] = sk['value']
    if i.get('color') and ic.startswith('leather_'):
        r, g, b = (int(x) for x in i['color'].split(','))
        e['col'] = (r << 16) | (g << 8) | b
    if i.get('glowing'): e['g'] = 1
    lo = lore(i)
    if lo: e['l'] = lo
    if i.get('dungeon_item'): e['d'] = 1
    out_items.append(e)
out_items.sort(key=lambda e: e['n'].lower())
json.dump(out_items, open(out, 'w'), separators=(',', ':'), ensure_ascii=False)
print(len(out_items), 'items; unmapped:', missing)
