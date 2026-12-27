"""
Where can a small c stand in a German or English word, and where must it be an e? Text recognition loses the thin bar of the e in
many a typeface and reads "cin" for "ein". This counts both letters and writes down as few surroundings as needed to tell them apart, for
app/src/main/res/raw/letters_*.txt. It reads books whose copyright has ended (Project Gutenberg), speeches of the European Parliament
and the word list of Unix, all of them free, and our own words.txt.

    python3 letters.py          fetches the books into ./books and writes both tables
    python3 letters.py --test   leaves one book of each language out and says how well the tables do on it
"""
import collections, io, os, random, re, sys, urllib.request, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
RAW = os.path.join(HERE, '../../app/src/main/res/raw')
GUTENBERG = 'https://raw.githubusercontent.com/GITenberg/{0}/master/{1}.txt'
NLTK = 'https://raw.githubusercontent.com/nltk/nltk_data/gh-pages/packages/corpora/{0}.zip'
GERMAN = ('Also-sprach-Zarathustra--Ein-Buch-f-r-Alle-und-Keinen_7205 BuddenbrooksVerfall-einer-Familie_34811 Casanovas-Heimfahrt_18148 '
          'Demian--Die-Geschichte-von-Emil-Sinclairs-Jugend_41907 Der-Golem_51476 Der-Prozess-Roman_69327 Der-Schimmelreiter_74008 '
          'Der-Stechlin-Roman_53628 Der-Tod-in-Venedig_12108 Der-Untertan_38126 Die-Biene-Maja-und-ihre-Abenteuer_21021 Effi-Briest_5323 '
          'Frau-Jenny-TreibelRoman-aus-der-Berliner-Gesellschaft_46184 Heidis-Lehr-und-Wanderjahre_7500 K-nigliche-HoheitRoman_35328 '
          'Peter-Camenzind_41051 Samtliche-Werke-1-2-Rodion-Raskolnikoff-Schuld-und-Suhne_58238 Siddhartha--eine-indische-Dichtung_2499 '
          'Trotzkopf-s-Brautzeit_37241').split()

# How many letters before and after are looked at, from little to much.
SIZES = [(1, 1), (2, 1), (1, 2), (2, 2), (3, 2), (2, 3), (3, 3), (3, 4), (4, 4), (5, 5)]
# An e is taken for a c about this often in a bad typeface, so an e has to be much more common in a place than a c.
SLIP = .012
# An e must have been seen this often between the same letters.
SEEN = {(2, 1): 4, (1, 2): 4, (2, 2): 3}
# Not what is left of a shortened name: "der R.schen Strasse", "ein Strauss'scher Walzer".
WORD = re.compile(r"(?<![\w.'\u2019])[^\W\d_]+(?:['\u2019][^\W\d_]+)*")


def plain(word):
    """Small letters and straight apostrophes. The sharp s is written as a big one, there are no other big letters."""
    return word.lower().replace('\u2019', "'").replace('\u00df', 'S')

def fetch(url):
    with urllib.request.urlopen(url, timeout=60) as r: return r.read()

def books():
    """The texts by language and name, fetched once."""
    at = os.path.join(HERE, 'books'); os.makedirs(at, exist_ok=True)
    for repo in GERMAN:
        f = f'{at}/de-{repo}.txt'; number = repo.rsplit('_', 1)[1]
        for name in (number + '-0', number + '-8', number):
            if os.path.exists(f): break
            try: open(f, 'wb').write(fetch(GUTENBERG.format(repo, name)))
            except urllib.error.HTTPError: pass
    for z in ('gutenberg', 'europarl_raw', 'words'):
        if not os.path.exists(f'{at}/{z}'): zipfile.ZipFile(io.BytesIO(fetch(NLTK.format(z)))).extractall(at)
    # Kafka's Verwandlung, Werther, and Pride and Prejudice are missing on purpose: the recognition is tried on their pages.
    out = {('de', f[3:-4]): f'{at}/{f}' for f in os.listdir(at) if f.startswith('de-')}
    out.update({('en', f): f'{at}/gutenberg/{f}' for f in os.listdir(f'{at}/gutenberg') if f.endswith('.txt')})
    for l, d in (('de', 'german'), ('en', 'english')): out.update({(l, f): f'{at}/europarl_raw/{d}/{f}' for f in os.listdir(f'{at}/europarl_raw/{d}')})
    return dict(sorted(out.items())), open(f'{at}/words/en').read().split()

def words(file):
    b = open(file, 'rb').read()
    try: t = b.decode('utf-8')
    except UnicodeDecodeError: t = b.decode('cp1252', 'replace')
    if 'START OF TH' in t[:20000]: t = t.split('***', 2)[-1]
    if 'END OF TH' in t[-25000:]: t = t[:t.rindex('END OF TH')]
    return WORD.findall(re.sub(r'(\w)-\s*\n\s*(\w)', r'\1\2', t))

def around(word, i, before, after):
    s = '#' * before + word + '#' * after; i += before
    return s[i - before:i] + '.' + s[i + 1:i + 1 + after]

def table(counts, least):
    """Short surroundings first. A longer one is only written down if it says something else than what is known by then."""
    n = [collections.defaultdict(lambda: [0, 0]) for _ in SIZES]
    for word, times in counts.items():
        for i, letter in enumerate(word):
            if letter in 'ce':
                for k, size in enumerate(SIZES): n[k][around(word, i, *size)][letter == 'e'] += times
    rules = {}
    def known(place, before, after, k):
        for a, b in reversed(SIZES[:k]):
            if a <= before and b <= after:
                short = place[before - a:before + 1 + b]
                if short in rules: return rules[short]
        return 'e'
    for k, (before, after) in enumerate(SIZES):
        for place, (c, e) in n[k].items():
            if c + e < least: continue
            says = 'e' if e * SLIP > c else 'c'
            if says != known(place, before, after, k): rules[place] = says
    return rules, {p for k, s in enumerate(SIZES) if s in SEEN for p, (_, e) in n[k].items() if e >= SEEN[s]}

def tables(texts, listed, without=()):
    own = {'de': collections.Counter(), 'en': collections.Counter()}
    for (l, name), file in texts.items():
        if name not in without: own[l].update(plain(w) for w in words(file))
    ours = [plain(w) for line in open(f'{HERE}/words.txt', encoding='utf-8') if line[0] != '#' for w in line.split()]
    out = {}
    # Each language has heard a little of the other one.
    for l, other, part, times, least in (('de', 'en', .1, 1, 1), ('en', 'de', .02, 3, 3)):
        counts = collections.Counter(own[l])
        for w, c in own[other].items(): counts[w] += c * part
        for w in listed: counts[plain(w)] += times
        for w in ours: counts[w] += 40
        out[l] = table(counts, least)
    return out

def mend(rules, seen, word):
    """The same as Letters.kt in the app."""
    at = [i for i, x in enumerate(word) if x == 'c' and not word[i + 1:i + 2].isupper()]
    w = list(plain(word))
    if not at or len(w) != len(word): return word
    def says(i):
        s = ''.join(w)
        return next((rules[p] for p in (around(s, i, *size) for size in reversed(SIZES)) if p in rules), 'e')
    if all(says(i) == 'c' for i in at): return word
    for i in at: w[i] = 'e'
    for _ in range(6):
        wrong = next((i for i in at if w[i] != (says(i) if all(around(''.join(w), i, *s) in seen for s in SEEN) else 'c')), None)
        if wrong is None: break
        w[wrong] = 'e' if w[wrong] == 'c' else 'c'
    return ''.join(w[i] if i in at else x for i, x in enumerate(word))

if __name__ == '__main__':
    texts, listed = books()
    if '--test' in sys.argv:
        left = {'de': GERMAN[9], 'en': 'melville-moby_dick.txt'}; made = tables(texts, listed, left.values()); chance = random.Random(1)
        for l, name in left.items():
            rules, seen = made[l]; ws = words(texts[l, name]); chance.shuffle(ws); withc = [w for w in ws[:50000] if 'c' in w]
            slipped = [(''.join('c' if x == 'e' and chance.random() < .12 else x for x in w), w) for w in ws[:50000] if 'e' in w]; slipped = [(a, b) for a, b in slipped if a != b]
            harmed = collections.Counter((w, mend(rules, seen, w)) for w in withc if mend(rules, seen, w) != w); good = sum(mend(rules, seen, a) == b for a, b in slipped)
            print(f'{name}: {100 * good / len(slipped):.1f}% of {len(slipped)} misread words mended, {sum(harmed.values())} of {len(withc)} right ones spoilt {harmed.most_common(5)}')
    else:
        os.makedirs(RAW, exist_ok=True)
        for l, (rules, seen) in tables(texts, listed).items():
            with open(f'{RAW}/letters_{l}.txt', 'w', encoding='utf-8', newline='\n') as f:
                f.write('# Made by tools/letters/letters.py. The places where a c stands, where an e stands, and where an e was seen at all.\n')
                for some in ([p for p in rules if rules[p] == 'c'], [p for p in rules if rules[p] == 'e'], seen): f.write(' '.join(sorted(some)) + '\n')
            print(l, len(rules), 'rules', len(seen), 'places', os.path.getsize(f.name) // 1024, 'kB')
