#!/usr/bin/env python3
"""Строи офлайн базата на приложението.

Употреба: build_db.py <Flipper-IRDB> <SmartIR> <IRremoteESP8266> <ac.txt> <изходна папка>
  codes.bin - дистанционни за телевизори, приемници и т.н. (Flipper-IRDB, CC0)
  ac.bin    - таблици за климатици (SmartIR, MIT + генерирани от acgen)
"""
import base64, collections, glob, gzip, json, os, re, sys, zlib
from multiprocessing import Pool

FLIPPER, SMARTIR, IRREMOTE, ACTXT, OUT = sys.argv[1:6]

# ---------------------------------------------------------------- помощни
def varint(n):
    if n < 0: raise ValueError(n)
    b = bytearray()
    while True:
        if n < 128:
            b.append(n); return bytes(b)
        b.append(n & 127 | 128); n >>= 7

def text(s):
    b = s.encode(); return varint(len(b)) + b

def cluster(hist, ratio):
    """Групира близки времена (µs -> брой) и връща {време: център}."""
    total = sum(hist.values())
    # при голяма таблица единичните стойности са шум и не образуват собствена група
    floor = total * 0.0005 if total > 2000 else 0
    groups = []
    for v in sorted(v for v, c in hist.items() if c >= floor):
        if groups:
            g = groups[-1]
            mean = sum(a * b for a, b in g) / sum(b for _, b in g)
            if v <= mean * ratio + 20 and v <= g[0][0] * ratio * 1.12 + 40:
                g.append((v, hist[v])); continue
        groups.append([(v, hist[v])])
    centers = [sum(a * b for a, b in g) / sum(b for _, b in g) for g in groups]
    out = {}
    for v in sorted(hist):
        best = min(centers, key=lambda c: abs(c - v) / max(c, 1))
        if abs(best - v) > best * 0.16 + 60:
            centers.append(float(v)); best = float(v)
        out[v] = best
    return {k: int(round(c)) for k, c in out.items()}

def quantize(signals, ratio=1.18):
    """signals: списък от списъци с времена; връща същите, но изчистени от шум."""
    hm, hs = collections.Counter(), collections.Counter()
    for s in signals:
        hm.update(s[0::2]); hs.update(s[1::2])
    cm, cs = cluster(hm, ratio), cluster(hs, ratio)
    for h, c in ((hm, cm), (hs, cs)):
        for v in h:
            assert abs(c[v] - v) <= v * 0.22 + 75, (v, c[v])
    return [[(cs if i & 1 else cm)[v] for i, v in enumerate(s)] for s in signals]

def to_pairs(t):
    t = list(t)
    if len(t) & 1: t.append(30000)
    return list(zip(t[0::2], t[1::2]))

# ---------------------------------------------------------------- дистанционни
CATS = ['tv', 'ac', 'stb', 'projector', 'audio', 'fan', 'led', 'disc', 'camera', 'vacuum',
        'heater', 'air', 'streaming', 'display', 'other']
CAT = {c: i for i, c in enumerate(CATS)}
FOLDERS = {
    'TVs': 'tv', 'Universal_TV_Remotes': 'tv', 'ACs': 'ac', 'Cable_Boxes': 'stb', 'DVB-T': 'stb', 'TV_Tuner': 'stb',
    'Projectors': 'projector', 'Audio_and_Video_Receivers': 'audio', 'SoundBars': 'audio', 'Speakers': 'audio',
    'CD_Players': 'audio', 'MiniDisc': 'audio', 'Head_Units': 'audio', 'Car_Multimedia': 'audio', 'Multimedia': 'streaming',
    'Fans': 'fan', 'LED_Lighting': 'led', 'Blu-Ray': 'disc', 'DVD_Players': 'disc', 'VCR': 'disc', 'Laserdisc': 'disc',
    'Cameras': 'camera', 'CCTV': 'camera', 'Vacuum_Cleaners': 'vacuum', 'Window_cleaners': 'vacuum',
    'Heaters': 'heater', 'Fireplaces': 'heater', 'Air_Purifiers': 'air', 'Humidifiers': 'air', 'Dust_Collectors': 'air',
    'Streaming_Devices': 'streaming', 'Consoles': 'streaming', 'Computers': 'streaming',
    'Monitors': 'display', 'Touchscreen_Displays': 'display', 'Digital_Signs': 'display', 'Whiteboards': 'display',
    'Videoconferencing': 'display',
}
PROTOS = ['NEC', 'NECext', 'NEC42', 'NEC42ext', 'Samsung32', 'RC5', 'RC5X', 'RC6', 'SIRC', 'SIRC15', 'SIRC20',
          'Kaseikyo', 'RCA', 'Pioneer']
PROTO = {p.lower(): i for i, p in enumerate(PROTOS)}
RAW = 255
# Битовете, които протоколът наистина предава (адрес, команда)
WIDTH = [(0xFF, 0xFF), (0xFFFF, 0xFFFF), (0x1FFF, 0xFF), (0x3FFFFFF, 0xFFFF), (0xFF, 0xFF), (0x1F, 0x3F), (0x1F, 0x3F), (0xFF, 0xFF), (0x1F, 0x7F),
         (0xFF, 0x7F), (0x1FFF, 0x7F), (0x3FFFFFF, 0x3FF), (0xF, 0xFF), (0xFF, 0xFF)]

def canon(p, a, c):
    """Един и същ сигнал - един и същ запис. Същото прави Protocols.canon в приложението."""
    # RC5 с команда над 63: седмият бит се предава обърнат на мястото на втория стартов бит, т.е. това е RC5X
    if PROTOS[p] == 'RC5' and c & 0x40: p = PROTOS.index('RC5X')
    return p, a & WIDTH[p][0], c & WIDTH[p][1]

def simplify(f, pairs):
    """Суров запис на обикновен NEC/Samsung32 код -> (протокол, адрес, команда)."""
    near = lambda v, r: abs(v - r) <= r * 0.2
    if len(pairs) < 13: return None
    # Sony SIRC: битът е в дължината на импулса; 12, 15 или 20 бита
    if near(pairs[0][0], 2400) and near(pairs[0][1], 600) and 38000 <= f <= 41000:
        for n, name in ((12, 'sirc'), (15, 'sirc15'), (20, 'sirc20')):
            k = n + 1
            if len(pairs) % k or any(pairs[i:i + k][:-1] != pairs[:k][:-1] or pairs[i + k - 1][0] != pairs[k - 1][0] for i in range(0, len(pairs), k)): continue
            m = [a for a, _ in pairs[1:k]]
            if any(not near(b, 600) for _, b in pairs[1:k - 1]) or any(not near(a, 600) and not near(a, 1200) for a in m): continue
            v = sum(1 << i for i, a in enumerate(m) if a > 900)
            return (PROTO[name], v >> 7, v & 127)
        return None
    # Kaseikyo (Panasonic, Denon...)
    if near(pairs[0][0], 3456) and near(pairs[0][1], 1728) and 36000 <= f <= 39000 and len(pairs) >= 50 and len(pairs) % 50 == 0:
        fr = [tuple(s > 850 for _, s in pairs[i + 1:i + 49]) for i in range(0, len(pairs), 50)]
        if any(x != fr[0] for x in fr) or any(not 250 <= a <= 650 or not 250 <= b <= 1500 for a, b in pairs[1:49]): return None
        d = [sum(1 << k for k in range(8) if fr[0][i * 8 + k]) for i in range(6)]
        par = d[0] ^ d[1]; par = par & 15 ^ par >> 4
        if d[2] & 15 != par or d[5] != d[2] ^ d[3] ^ d[4]: return None
        return (PROTO['kaseikyo'], d[4] >> 6 << 24 | (d[0] | d[1] << 8) << 8 | d[2] & 240 | d[3] & 15, (d[4] & 63) << 4 | d[3] >> 4)
    if not 36000 <= f <= 40300 or len(pairs) < 34: return None
    (a, b) = pairs[0]
    if near(a, 9000) and near(b, 4500): sam = False
    elif near(a, 4500) and near(b, 4500): sam = True
    else: return None
    def frame(ps):
        v = 0
        for i, (m, s) in enumerate(ps[1:33]):
            if not 350 <= m <= 800: return None
            if 1300 <= s <= 2000: v |= 1 << i
            elif not 350 <= s <= 800: return None
        return v
    v = frame(pairs)
    if v is None or not 350 <= pairs[33][0] <= 800 or pairs[33][1] < 5000: return None
    i = 34                       # след кадъра са позволени само повторения
    while i < len(pairs):
        if len(pairs) - i >= 34 and near(pairs[i][0], a) and near(pairs[i][1], b) and frame(pairs[i:i + 34]) == v: i += 34
        elif not sam and near(pairs[i][0], 9000) and near(pairs[i][1], 2250): i += 2
        else: return None
    b0, b1, b2, b3 = (v >> k & 255 for k in (0, 8, 16, 24))
    if sam: return (PROTO['samsung32'], b0, b2) if b0 == b1 and b2 ^ b3 == 255 else None
    if b0 ^ b1 == 255 and b2 ^ b3 == 255: return (PROTO['nec'], b0, b2)
    return (PROTO['necext'], b0 | b1 << 8, b2 | b3 << 8)

def parse_ir(path):
    out, cur = [], {}
    def flush():
        if 'name' not in cur or 'type' not in cur: return
        name = cur['name'].strip()
        if not name or re.fullmatch(r'(unknown)+([ _-]*\w*)?', name, re.I): return
        try:
            if cur['type'] == 'parsed':
                p = PROTO.get(cur['protocol'].lower())
                if p is None: return
                le = lambda s: int.from_bytes(bytes.fromhex(s.replace(' ', ''))[:4], 'little')
                out.append((name, canon(p, le(cur['address']), le(cur['command']))))
            else:
                t = [int(x) for x in cur['data'].split()]
                f = int(cur.get('frequency', '38000'))
                if len(t) < 6 or min(t) <= 0 or not 20000 <= f <= 60000: return
                t = quantize([t])[0]
                p = to_pairs(t)
                if len(p) > 1200 or sum(t) > 1500000: return
                out.append((name, simplify(f, p) or (RAW, f, tuple(p))))
        except (KeyError, ValueError):
            return
    with open(path, encoding='utf-8', errors='replace') as fh:
        for line in fh:
            line = line.strip()
            if line.startswith('#') or ':' not in line: continue
            k, v = line.split(':', 1); k = k.strip().lower(); v = v.strip()
            if k == 'name': flush(); cur = {}
            if k == 'data' and 'data' in cur: v = cur['data'] + ' ' + v
            cur[k] = v
    flush()
    return path, out

def key(n): return re.sub(r'[^a-z0-9+]', '', n.lower().replace('-', '~') if n.endswith('-') else n.lower())

def guess(names, hint):
    """Познава вида на уреда по описанието или по бутоните му."""
    h = hint.lower()
    for pat, cat in [(r'air.?con|aircon|\ba/?c\b|klima', 'ac'), (r'project|beamer|dlp|hd-ila', 'projector'),
                     (r'sound.?bar|receiver|\bavr?\b|amplif|tuner|\bcd\b|cd-r|cassette|audio|surround|hi-?fi|speaker|karaoke|ipod|mp3|stereo|pre-amp|mini-?disc|music|subwoofer|sacd', 'audio'),
                     (r'dvd|blu-?ray|\bbd\b|\bbd[-_ ]|vcr|laser|vhs|video cassette', 'disc'),
                     (r'satel|\bsat\b|cable|set.?top|\bstb\b|decoder|dvb|dss|dish|tivo|dvr|pvr|freeview|\bbox\b', 'stb'),
                     (r'\btv\b|\blcd\b|plasma|hdtv|\bled tv|oled|television', 'tv'),
                     (r'camera|camcorder|\bcam\b', 'camera'), (r'monitor|display|screen', 'display'),
                     (r'\bfan\b|ventil', 'fan'), (r'light|\bled\b|\brgb\b|lamp', 'led'), (r'humidif|purif', 'air'),
                     (r'media|streamer|\bxbmc\b|\bkodi\b|roku|apple', 'streaming')]:
        if re.search(pat, h): return cat
    n = {re.sub(r'[^a-z0-9+]', '', x.lower()) for x in names} | {x.lower().strip() for x in names}
    has = lambda *a: any(x in n for x in a)
    ch = has('ch+', 'channelup', 'chup', 'chnext', 'ch_next', 'p+', 'prog+', 'channel+', 'program+')
    vol = has('vol+', 'volup', 'volumeup', 'volume+', 'v+', 'vol_up')
    digits = has('1') and has('5') and has('9')
    disc = has('eject', 'open/close', 'openclose', 'angle', 'title', 'topmenu') and has('play', 'stop')
    if has('temp+', 'tempup', 'cool', 'heat', 'dehumidify') and not digits: return 'ac'
    if disc: return 'disc'
    if has('phono', 'tuner', 'fm', 'am', 'tape', 'bass+', 'cd') and not (ch and has('text', 'pip')): return 'audio'
    if has('keystone', 'keystone+', 'lens'): return 'projector'
    if (ch or digits) and has('guide', 'epg', 'dvr', 'tv/radio', 'sat', 'favorite', 'opt') and not has('pip', 'source', 'input', 'pcvga'): return 'stb'
    if (ch or digits) and (vol or has('mute')): return 'tv'
    if has('flash', 'strobe', 'fade') and has('red', 'r', 'white', 'w'): return 'led'
    if vol: return 'audio'
    if has('play') and has('pause', 'stop'): return 'disc'
    return 'other'

SPELL = {'lg': 'LG', 'jvc': 'JVC', 'tcl': 'TCL', 'rca': 'RCA', 'nec': 'NEC', 'gree': 'Gree', 'neo': 'NEO', 'aoc': 'AOC', 'beko': 'Beko',
         'akai': 'Akai', 'sony': 'Sony', 'bose': 'Bose', 'finlux': 'Finlux', 'benq': 'BenQ', 'aeg': 'AEG', 'viewsonic': 'ViewSonic',
         'xiaomi': 'Xiaomi', 'humax': 'Humax', 'tp-link': 'TP-Link', 'hp': 'HP', 'nad': 'NAD', 'kef': 'KEF', 'jbl': 'JBL', 'ok': 'OK',
         'aux': 'AUX', 'generalelectric': 'General Electric', 'ggeneralelectric': 'General Electric', 'dalkin': 'Daikin', 'hyndai': 'Hyundai',
         'delonghi': "De'Longhi", 'vailland': 'Vaillant', 'coopersharper': 'Cooper & Hunter', 'fujitsugeneral': 'Fujitsu', 'mitsubishiheavyindustries': 'Mitsubishi Heavy',
         'toshibacarrier': 'Toshiba', 'panasonicviera': 'Panasonic', 'kelonhisense': 'Hisense', 'royal': 'Royal Clima'}
def bkey(b): return re.sub(r'[\s_.&/\'-]+', '', b.lower())
def nice(b):
    b = re.sub(r'[\s_]+', ' ', b).strip()
    k = bkey(b)
    if k in SPELL: return SPELL[k]
    if b.isupper() and len(b) > 3 or b.islower(): b = ' '.join(w.capitalize() for w in b.split())
    return b
BAD_BRANDS = {'unknown', 'other', 'misc', 'miscellaneous', 'various', 'generic', 'nec1', 'universal', 'nobrand', 'noname', 'na',
              '(generic)', 'unknownbrand', 'brandunknown', 'genericunknownbrand', 'usercreated'}

def digits(uniq):
    """Цифрите в едно дистанционно: '0'..'9' -> код."""
    out = {}
    for n, c in uniq:
        m = re.fullmatch(r'(?:num|number|digit|key|btn|button)?[ _-]*(\d)', n.strip().lower())
        if m: out.setdefault(m[1], c)
    return out

def fill_zero(final):
    """В някои записи има 1-9, но липсва 0. Допълва се само ако други дистанционни на същата марка имат
    абсолютно същите кодове за 1-9 и всички са съгласни за кода на 0."""
    nine = lambda d: tuple(d.get(x) for x in '123456789')
    # 0 с кода на съвсем друг бутон (напр. „Напред“) е грешка при преписване
    copied = lambda uniq, d: '0' in d and any(c == d['0'] and re.search(r'fast|forward|rewind|play|pause|stop|vol|mute|power', n.lower()) for n, c in uniq)
    known = collections.defaultdict(set)
    for b, _, _, uniq, _ in final:
        d = digits(uniq)
        if '0' in d and None not in nine(d) and not copied(uniq, d): known[bkey(b), nine(d)].add(d['0'])
    done = collections.Counter()
    for b, _, _, uniq, _ in final:
        d = digits(uniq)
        if copied(uniq, d):
            z = known.get((bkey(b), nine(d)), ())
            if len(z) == 1:
                uniq[:] = [(n, next(iter(z)) if c == d['0'] and digits([(n, c)]) else c) for n, c in uniq]; done[b + ' (поправена)'] += 1
            continue
        if '0' in d or None in nine(d) or any(re.search(r'0|zero|\bten\b|^o$', n.lower()) and re.search(r'^\W*(0|10|o|ten|zero)\b|0[/_ ]|[/_ ]0$', n.lower()) for n, _ in uniq): continue
        z = known.get((bkey(b), nine(d)), ())
        if len(z) == 1 and next(iter(z)) not in d.values(): uniq.append(('0', next(iter(z)))); done[b] += 1
    print('допълнена цифра 0:', dict(done))

def locate(rel):
    """Път във Flipper-IRDB -> (категория или None, марка, модел, описание, източник)."""
    p = rel.split('/')
    stem = os.path.splitext(p[-1])[0]
    if p[0] != '_Converted_':
        brand = p[1] if len(p) > 2 else stem.split('_')[0]
        cat = FOLDERS.get(p[0], 'other')
        model = stem
        return cat, brand, model, stem, 0
    if len(p) < 5: return None
    brand = p[3]
    if p[1] == 'CSV' and len(p) >= 6:
        kind, _, model = p[4].partition('_')
        hint = '' if kind == 'Unknown' else p[4].replace('_', ' ')
        return None, brand, (model or kind) , hint + ' ' + model.replace('_', ' '), 1
    return None, brand, stem, stem.replace('_', ' '), 1

def clean_model(model, brand):
    m = re.sub(r'[\s_]+', ' ', model).strip()
    m = re.sub('^' + re.escape(brand) + r'[\s_-]*', '', m, flags=re.I).strip(' -_')
    return m[:60]

def build_codes():
    files = sorted(glob.glob(FLIPPER + '/**/*.ir', recursive=True))
    with Pool() as pool: parsed = pool.map(parse_ir, files, chunksize=50)
    spelling, remotes, csv = {}, [], {}
    for path, buttons in parsed:
        loc = locate(os.path.relpath(path, FLIPPER))
        if not loc or not buttons: continue
        cat, brand, model, hint, src = loc
        if '/CSV/' in path:   # едно дистанционно може да е в няколко файла (по адрес)
            k = os.path.dirname(path)
            if k in csv: csv[k][4].extend(buttons); continue
            csv[k] = r = [cat, brand, model, hint, list(buttons), src]
            remotes.append(r)
        else: remotes.append([cat, brand, model, hint, list(buttons), src])
    for r in remotes:
        k = bkey(r[1])
        if k in BAD_BRANDS or not k: r[1] = ''
        elif r[5] == 0 and k not in spelling: spelling[k] = nice(r[1])
    final, seen = [], {}
    for cat, brand, model, hint, buttons, src in sorted(remotes, key=lambda r: r[5]):
        if bkey(brand) == 'example': continue   # примерни файлове, а не истински уред
        uniq, names = [], set()
        for n, c in buttons:
            if (n.lower(), c) in names: continue
            names.add((n.lower(), c)); uniq.append((n, c))
        if len(uniq) < 2 and cat != 'other' and src: continue
        k = bkey(brand)
        b = spelling.setdefault(k, nice(brand)) if k else ''
        cat = cat or guess([n for n, _ in uniq], hint)
        m = clean_model(model, b)
        sig = (k, cat, frozenset(c for _, c in uniq))
        if sig in seen:
            r = seen[sig]
            if m and m not in r[1] and len(r[1]) < 4: r[1].append(m)
            continue
        r = [b, [m] if m else [], cat, uniq, src]
        seen[sig] = r; final.append(r)
    fill_zero(final)
    strings, sidx = [], {}
    def S(s):
        if s not in sidx: sidx[s] = len(strings); strings.append(s)
        return varint(sidx[s])
    raws, ridx, body = [], {}, bytearray()
    final.sort(key=lambda r: (CAT[r[2]], r[0].lower(), r[4]))
    for b, models, cat, uniq, src in final:
        body += S(b) + S(' · '.join(models)) + bytes([CAT[cat], src]) + varint(len(uniq))
        for n, c in uniq:
            body += S(n)
            if c[0] == RAW:
                if c not in ridx: ridx[c] = len(raws); raws.append(c)
                body += bytes([RAW]) + varint(ridx[c])
            else: body += bytes([c[0]]) + varint(c[1]) + varint(c[2])
    out = bytearray(b'LDB1') + varint(len(strings)) + b''.join(text(s) for s in strings)
    out += varint(len(raws))
    for _, f, pairs in raws:
        d = sorted(set(pairs)); ix = {p: i for i, p in enumerate(d)}
        out += varint(round(f / 100)) + varint(len(d)) + b''.join(varint(a) + varint(c) for a, c in d)
        out += varint(len(pairs)) + b''.join(varint(ix[p]) for p in pairs)
    out += varint(len(final)) + body
    data = gzip.compress(bytes(out), 9, mtime=0)
    open(OUT + '/codes.bin', 'wb').write(data)
    cats = collections.Counter(r[2] for r in final)
    print(f'codes.bin: {len(final)} дистанционни, {sum(len(r[3]) for r in final)} бутона, {len(raws)} raw, '
          f'{len(set(r[0] for r in final))} марки, {len(out)/1e6:.1f} MB -> {len(data)/1e6:.2f} MB')
    print(dict(cats))

# ---------------------------------------------------------------- климатици
MODES = ['auto', 'cool', 'heat', 'dry', 'fan']
MODEMAP = {'heat_cool': 0, 'auto': 0, 'cool': 1, 'cold': 1, 'heat': 2, 'dry': 3, 'humidity': 3, 'fan_only': 4, 'fan': 4}
def fanname(f):
    k = re.sub(r'[\s_-]+', '', f.lower())
    m = {'': 'auto', 'mid': 'medium', 'med': 'medium', 'middle': 'medium', 'normal': 'medium', 'silent': 'quiet', 'silence': 'quiet', 'night': 'quiet', 'sleep': 'quiet',
         'lowest': 'min', 'ultralow': 'min', 'highest': 'max', 'top': 'max', 'maximum': 'max', 'superhigh': 'max', 'powerful': 'turbo', 'hipower': 'turbo',
         'lowmedium': 'lowmid', 'mediumlow': 'lowmid', 'mediumhigh': 'midhigh', 'econo': 'eco'}
    if re.fullmatch(r'(level|l)?\d', k): return 'l' + k[-1]
    return m.get(k, k)
def swingname(s):
    k = re.sub(r'[\s_-]+', '', s.lower())
    m = {'stop': 'off', 'static': 'off', 'fixed': 'off', 'swingoff': 'off', 'stopswing': 'off', 'swing': 'on', 'updown': 'on', 'verticalswing': 'vertical',
         'vswing': 'vertical', 'horizontalswing': 'horizontal', 'hswing': 'horizontal', 'highest': 'top', 'lowest': 'bottom', 'middle': 'mid', 'medium': 'mid', 'center': 'mid', 'up': 'top', 'down': 'bottom'}
    return m.get(k, k)

def broadlink(s):
    b = base64.b64decode(s)
    if len(b) < 6 or b[0] != 0x26: raise ValueError('not IR')
    n = b[2] | b[3] << 8; d = b[4:4 + n]; out = []; i = 0
    while i < len(d):
        v = d[i]; i += 1
        if v == 0:
            if i + 1 >= len(d): break
            v = d[i] << 8 | d[i + 1]; i += 2
        if v: out.append(round(v * 8192 / 269))
    return out
def decode(s, d):
    c, e = d['supportedController'], d['commandsEncoding']
    if e == 'Base64' and c == 'Broadlink': t = broadlink(s)
    elif c == 'ESPHome': t = [abs(int(x)) for x in (json.loads(s) if isinstance(s, str) else s)]
    elif c == 'LOOKin': t = [abs(int(x)) for x in s.split()]
    else: raise ValueError(c)
    if len(t) < 20: raise ValueError('short')
    return t

def pack_table(meta, freq, temps, modes, fans, swings, extras, states):
    """extras: {име: времена}; states: {(mode,fan,swing,temp): времена}"""
    keys = list(states); en = list(extras)
    # последната пауза не носи информация - уеднаквява се
    raw = []
    for t in [extras[k] for k in en] + [states[k] for k in keys]:
        t = list(t)
        if len(t) & 1: t.append(30000)
        t[-1] = 30000
        raw.append(t)
    pairs = [tuple(to_pairs(s)) for s in quantize(raw)]
    pd = collections.Counter(p for s in pairs for p in s)
    d = [p for p, _ in pd.most_common()]; ix = {p: i for i, p in enumerate(d)}
    sigs, si = [], {}
    for s in pairs:
        if s not in si: si[s] = len(sigs); sigs.append(s)
    body = bytearray(varint(len(d)) + b''.join(varint(a) + varint(b) for a, b in d) + varint(len(sigs)))
    for s in sigs: body += varint(len(s)) + b''.join(varint(ix[p]) for p in s)
    for i in range(len(en)): body += varint(si[pairs[i]])
    where = {k: si[pairs[len(en) + i]] for i, k in enumerate(keys)}
    for m in modes:
        for f in fans:
            for w in swings:
                for t in range(temps[0], temps[1] + 1): body += varint(where.get((m, f, w, t), -1) + 1)
    z = zlib.compress(bytes(body), 9)
    lst = lambda a: varint(len(a)) + b''.join(text(x) for x in a)
    head = varint(round(freq / 100)) + varint(temps[0]) + varint(temps[1]) + varint(len(modes)) + bytes(modes) + lst(fans) + lst(swings) + lst(en)
    head += varint(len(body)) + varint(len(z)) + z
    return head, len(d), len(sigs), len(body), len(z), meta

def smart_table(path):
    d = json.load(open(path, encoding='utf-8-sig'))
    code = os.path.splitext(os.path.basename(path))[0]
    cmds = d['commands']; lo, hi = int(d['minTemperature']), int(d['maxTemperature'])
    if hi > 45 or hi - lo > 25: return code, 'fahrenheit'
    states, extras, modes, fans, swings = {}, {}, [], [], []
    try: extras['off'] = decode(cmds['off'], d)
    except Exception as e: return code, 'off: ' + str(e)[:40]
    if 'on' in cmds:
        try: extras['on'] = decode(cmds['on'], d)
        except Exception: pass
    fnames = [f for f in d.get('fanModes', [])] or ['auto']; snames = d.get('swingModes') or [None]
    bad = 0
    cache = {}
    def dec(s):
        k = s if isinstance(s, str) else json.dumps(s)
        if k not in cache:
            try: cache[k] = decode(s, d)
            except Exception: cache[k] = None
        return cache[k]
    for mn in d['operationModes']:
        if mn.lower() not in MODEMAP or mn not in cmds: continue
        m = MODEMAP[mn.lower()]
        if m in modes: continue
        got = 0
        for fn in fnames:
            for sn in snames:
                node = cmds[mn]
                for k in (fn, sn):
                    if isinstance(node, dict) and k is not None and k in node: node = node[k]
                f, w = fanname(fn), swingname(sn) if sn else ''
                for t in range(lo, hi + 1):
                    s = node
                    if isinstance(s, dict): s = s.get(str(t), s.get(f'{t}.0'))
                    if not s or isinstance(s, dict): continue
                    r = dec(s)
                    if not r: bad += 1; continue
                    if (m, f, w, t) not in states: states[(m, f, w, t)] = r; got += 1
                    if f not in fans: fans.append(f)
                    if w not in swings: swings.append(w)
        if got: modes.append(m)
    if len(states) < 4: return code, 'empty'
    modes.sort()
    brand = nice(d['manufacturer'].strip())
    models = [str(x).strip()[:40] for x in d.get('supportedModels', []) if str(x).strip() and str(x).lower() != 'unknown'][:12]
    f = 38000
    return code, pack_table(('s' + code, brand, [brand], models, 1), f, (lo, hi), modes, fans, swings, extras, states)

# Марки, които се продават в България и ползват чужд протокол (OEM). Влияе само на подредбата при търсене.
ALIASES = {
    'GREE': ['Gree', 'Cooper & Hunter', 'Sinclair', 'Tosot', 'Inventor', 'Daitsu', 'Vaillant'],
    'KELVINATOR': ['Gree', 'Sinclair', 'Cooper & Hunter'],
    'COOLIX': ['Midea', 'Toshiba', 'Beko', 'Bosch', 'Comfee', 'Kaysun', 'Carrier', 'Inventor'], 'MIDEA': ['Midea', 'Comfee', 'Kaysun', 'Carrier', 'Inventor'],
    'ELECTRA_AC': ['AUX', 'Electra', 'Electrolux'], 'TCL112AC': ['TCL', 'Daewoo', 'Tesla'], 'TEKNOPOINT': ['TCL'],
    'KELON': ['Hisense', 'Kelon'], 'LG': ['LG'], 'LG2': ['LG'], 'SAMSUNG_AC': ['Samsung'],
}
HEADERS = {'COOLIX': 'Coolix', 'LG2': 'LG', 'TCL112AC': 'Tcl', 'TEKNOPOINT': 'Tcl', 'ELECTRA_AC': 'Electra', 'KELON': 'Kelon'}
def proto_brands(proto):
    base = proto.split('_')[0]; base = re.sub(r'\d+$', '', base)
    name = HEADERS.get(proto, base)
    out = list(ALIASES.get(proto, [])); models = []
    src = IRREMOTE + '/src/'
    hits = [f for f in os.listdir(src) if f.lower() == f'ir_{name.lower()}.h']
    if proto.startswith('MITSUBISHI_HEAVY'): hits = ['ir_MitsubishiHeavy.h']
    for f in hits:
        for line in open(src + f, encoding='utf-8', errors='replace'):
            m = re.match(r'//\s+Brand:\s*([^,]+),\s*Model\w*:\s*(.+)', line)
            if not m: continue
            tag = re.search(r'\(([A-Z0-9_]+)(?:/\d+)?\)\s*$', m.group(2))
            if tag and tag.group(1).startswith(base) and tag.group(1) != proto: continue
            b = nice(re.sub(r'\(.*?\)', '', m.group(1)))
            if b == 'Mitsubishi' : b = 'Mitsubishi Electric'
            if b not in out: out.append(b)
            if b == out[0]: models.append(re.sub(r'\s*(A/C|remote|\([A-Z0-9_]+\))\s*', ' ', m.group(2)).strip()[:40])
    if proto.startswith('MITSUBISHI') and 'HEAVY' not in proto: out = ['Mitsubishi Electric']
    if proto.startswith('MITSUBISHI_HEAVY'): out = ['Mitsubishi Heavy']
    if not out: out = [nice(base)]
    return out, models[:12]

def gen_table(chunk):
    name = chunk[0].split('|'); proto, model = name[1], name[2]
    extras, states, freq = {}, {}, 38000
    for l in chunk[1:]:
        p = l.split('|')
        if p[0] == 'X':
            extras[p[1]] = [int(x) for x in p[3].split(',')]; freq = int(p[2])
        else:
            states[(MODES.index(p[1]), p[3], p[4], int(p[2]))] = tuple(map(int, p[6].split(',')))
    modes = sorted({k[0] for k in states}); fans = ['auto', 'min', 'low', 'medium', 'high', 'max']; swings = ['off', 'on'] if any(k[2] == 'on' for k in states) else ['']
    if swings == ['']: states = {(m, f, '', t): v for (m, f, _, t), v in states.items()}
    ref = swings[0]
    # излишни скорости (дават същия сигнал) и градуси извън обхвата отпадат
    for i in range(len(fans) - 1, 0, -1):
        sig = lambda f: [states.get((m, f, ref, 24)) for m in modes]
        if any(sig(fans[i]) == sig(o) for o in fans[:i]): fans.pop(i)
    if fans == ['auto', 'min', 'medium', 'max'] or fans == ['auto', 'min', 'medium', 'high']: ren = {'min': 'low', 'max': 'high'}
    else: ren = {}
    temps = [t for t in range(16, 33)]
    c = [states.get((1, 'auto', ref, t)) for t in temps]
    while len(temps) > 2 and c[0] == c[1]: temps.pop(0); c.pop(0)
    while len(temps) > 2 and c[-1] == c[-2]: temps.pop(); c.pop()
    st = {(m, ren.get(f, f), w, t): v for (m, f, w, t), v in states.items() if f in fans and temps[0] <= t <= temps[-1]}
    fans = [ren.get(f, f) for f in fans]
    # режим, който дава същото като „авто“/„охлаждане“, не се поддържа от протокола
    keep = []
    for m in modes:
        s = [st.get((m, fans[0], ref, t)) for t in range(temps[0], temps[-1] + 1)]
        if any(s == [st.get((k, fans[0], ref, t)) for t in range(temps[0], temps[-1] + 1)] for k in keep if k != 0): continue
        keep.append(m)
    brands, models = proto_brands(proto)
    title = brands[0]
    return f'{proto}/{model}', pack_table((f'g{proto}.{model}', title, brands, models, 0), freq or 38000, (temps[0], temps[-1]), keep, fans, swings, extras,
                                          {k: v for k, v in st.items() if k[0] in keep})

def build_ac():
    chunks = []
    for l in open(ACTXT):
        if l.startswith('T|'): chunks.append([])
        chunks[-1].append(l.rstrip('\n'))
    with Pool() as pool:
        gen = pool.map(gen_table, chunks, chunksize=1)
        smart = pool.map(smart_table, sorted(glob.glob(SMARTIR + '/codes/climate/*.json')), chunksize=2)
    tables, fails, seen = [], collections.Counter(), {}
    for code, r in gen + smart:
        if isinstance(r, str): fails[r] += 1; continue
        if r[0] in seen:             # същите кодове под друга марка: таблицата е една, марките се събират
            fails['duplicate'] += 1
            _, _, brands, models, _ = seen[r[0]]
            print('  еднакви:', code, r[5][2], '->', seen[r[0]][0], brands)
            brands += [b for b in r[5][2] if b not in brands]; models += [m for m in r[5][3] if m not in models]
            continue
        ident, title, brands, models, src = r[5]
        seen[r[0]] = [ident, title, list(brands), list(models), src]; tables.append((code, r))
    lst = lambda a: varint(len(a)) + b''.join(text(x) for x in a)
    def meta(r):
        ident, title, brands, models, src = seen[r[0]]
        return text(ident) + text(title) + lst(brands) + lst(models) + bytes([src])
    data = b'LAC1' + varint(len(tables)) + b''.join(meta(r) + r[0] for _, r in tables)
    open(OUT + '/ac.bin', 'wb').write(data)
    print(f'ac.bin: {len(tables)} таблици, {sum(r[2] for _, r in tables)} сигнала, {len(data)/1e6:.2f} MB; пропуснати {dict(fails)}')
    print('най-много различни импулси:', sorted(((r[1], c) for c, r in tables), reverse=True)[:12])

if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    if len(sys.argv) < 7 or sys.argv[6] != 'ac': build_codes()
    if len(sys.argv) < 7 or sys.argv[6] != 'codes': build_ac()
