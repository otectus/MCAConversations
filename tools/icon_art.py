"""Conversation sprites. Coordinates describe the visible 16px grid, never atlas texels.

A stamp is a solid silhouette with optional internal seams. '/' starts the next
scanline, '.' skips a pixel. A new layer gets a four-connected ink edge, which
also separates it from earlier layers. Lowercase is local colour, uppercase
its shadow. Small glints are placed by hand after the silhouette is settled.
"""
from PIL import Image

COLORS = {
    '#': '281c19', 'w': 'fff0cc', 'p': 'e9cea0', 'P': 'b28a60',
    'g': 'e4b960', 'G': 'ad7134', 'b': 'bd7445', 'B': '82442f',
    'r': 'd75c57', 'R': '923542', 'h': 'ffaca0', 'i': 'c1c8c4',
    'I': '72818a', 's': '93bb81', 'S': '4c7967', 'a': '82babe',
    'A': '476d7a', 'v': 'bc8eac', 'V': '794e73', 'k': '50403b',
}
INK = {k: (*bytes.fromhex(v), 255) for k, v in COLORS.items()}


class Tile:
    def __init__(self, size=16):
        self.image = Image.new('RGBA', (size, size))

    def stamp(self, x, y, rows, *, edge=True):
        mask = {(x + dx, y + dy): c for dy, row in enumerate(rows.split('/'))
                for dx, c in enumerate(row) if c != '.'}
        if edge:
            for u, v in mask:
                for pos in ((u-1, v), (u+1, v), (u, v-1), (u, v+1)):
                    assert min(pos) >= 0 and max(pos) < self.image.width, (rows, pos)
                    self.image.putpixel(pos, INK['#'])
        for pos, c in mask.items():
            self.image.putpixel(pos, INK[c])
        return self

    def paint(self, x, y, rows):
        return self.stamp(x, y, rows, edge=False)


def heart():
    return Tile().stamp(2, 3,
        '.rrr....rrr./rhrrr..rrrrR/rwhrrrrrrrrR/rhrrrrrrrrrR/rrrrrrrrrrRR/'
        '.rrrrrrrrRR/..rrrrrrRR/...rrrrRR/....rrRR/.....RR')


def scales():
    t = Tile().stamp(2, 2, '.....gg/.....gg/wggggggggggg/.....GG/.....gg/'
                           '.....gg/.....gg/.....gg/.....gg/.....gG/....ggGG/..ggggGGGG')
    for x in (1, 10):
        t.stamp(x, 5, '..p../.p.p./.p.p./p...p/wgggg/.GGG.')
    return t.paint(7, 3, 'wg/gG')


def gear():
    # Quarter-turn symmetry about (7.5, 7.5), including the diagonal teeth.
    return Tile().stamp(2, 2,
        '.....gg/.gg..gg..gg/.wggggggggG/..gggggggG/..gg....gG/'
        'gggg....gggG/wggg....gggG/..gg....gG/..gggggggG/.ggGGGGGGGG/.gG..gG..GG/.....GG')


def mug():
    return (Tile().stamp(9, 5, 'ggggg/....g/....g/....G/....G/gggGG')
            .stamp(3, 4, 'iiiiiii/iIIIIII/iiiiiiI/gbbBbbB/gbbBbbB/gbbBbbB/bbbBbbB/BBBBBBB/iiiiiiI/IIIIIII')
            .stamp(2, 2, '..www/.wwwww.ww/wwwwwwwwp/ppppppppp'))


def speech():
    return (Tile().stamp(5, 2, '.ggggggg/wgggggggG/ggggggggG/ggggggggG/ggggggggG/'
                               '.GGGGGGGG/......GG/.......G')
            .stamp(2, 5, '.wwwwwww./wpppppppp/ppppppppp/pp#p#p#pp/ppppppppP/.ppppppP/..pp/.pp/.p'))


def motif(rows):
    """Centre the unoutlined silhouette, including any intentional internal air."""
    lines = rows.split('/')
    return Tile().stamp((16 - max(map(len, lines))) // 2, (16 - len(lines)) // 2, rows)


def scroll():
    return (motif('wwwwwwwwww/pgpppppppP/.PPPPPPPP/.wppppppP/.wpBBBBpP/.wppppppP/'
                  '.wpBBpppP/.wppppppP/.wppppppP/.PPPPPPPP/wwpppppppP/ppPPPPPPPP')
            .stamp(9, 9, '.r./hrR/.R'))


def clock():
    return motif('....gggg/..wggggggg/.wgwwwwwwgG/.gwpp#pppwG/ggwpp#ppppgG/'
                 'gwppp#ppppgG/gwppp####pgG/gwppppppppgG/.gpppppppPG/.gGpppppPGG/..GGGGGGGG/....GGGG')


def bell():
    return motif('.....gg/....g..g/....g..g/....gggg/...wggggG/..gwgggggG/..gwgggggG/'
                 '..gggggggG/..gggggggG/.GGGGGGGGGG/wwgggggggggG/GGGGGGGGGGGG/.....gg/.....GG')


def paired():
    return (Tile().stamp(6, 2, '.gg..gg/wggggggG/gggggggG/ggggggGG/.ggggGG/..ggGG/...GG')
            .stamp(2, 6, '.rr..rr/rhrrrrrR/hrrrrrrR/rrrrrrRR/.rrrrRR/..rrRR/...RR'))


def people():
    return (Tile().stamp(9, 3, '.gg./wggG/gggG/.GG').stamp(8, 8, '.gggg/gggggG/gggggG/GGGGGG')
            .stamp(4, 4, '.pp./wppP/pppP/.PP').stamp(2, 9, '..pppp/.wppppP/wppppppP/pppppppP/PPPPPPPP'))


def trio():
    return (Tile().stamp(1, 4, '.ggg/gggG/.ggg//.gggg/gggggG/gggggG/GGGGGG')
            .stamp(9, 4, '..ggg/..gggG/..ggg//.gggg/gggggG/gggggG/GGGGGG')
            .stamp(6, 2, '.pp/wppP/pppP/.pp').stamp(4, 8, '..pppp/.wppppP/wppppppP/pppppppP/PPPPPPPP'))


def book():
    return motif('.wwwpp..pppp/wpppppPPwppp/wpPPPpPPpPPP/wpppppPPwppp/wpPPppPPpPPp/'
                 'wpppppPPwppp/ppppppPPpppP/PPPPppPPppPP/bbbbBBBBbbbb/....BBBB')


def journal():
    return motif('.ppppppppp/bPPPPPPPPB/bgBBBBBBBB/bgbbbbbbbB/bgbbbbbbbB/bgbbbbGGGG/'
                 'bgbbbbGwgg/bgbbbbGGGG/bgbbbbbbbB/bgbbbbbbbB/bgbbbbbbbB/.BBBBBBBBB')


def hammer():
    return motif('..wii/.wiiii/wiiiiiI/.IIiiiII/..IIiIIb/...IIIbbB/....I.bbB/.......bbB/........bbB/.........bbB/..........BB')


def shield():
    return motif('....gg/..gggggg/wggiiiiggG/ggiiiiiiGG/giiiiiiiIG/giiiiiiiIG/giiiiiiiIG/'
                 '.giiiiiiG/.gGiiiiGG/..gGiiGG/...gGGG/....GG')


def crown():
    return motif('.....gg/g....wg....g/gg..wggg..gg/gwg.gggg.ggG/gggggggggggG/'
                 '.gggggggggG/.GGGGGGGGGG/.wgggrrgggg/.ggggRRGggG')


def pin():
    return motif('..rrr/.hrrrr/hrrwrrR/hrwwwrR/rrrwrRR/.rrrRR/.rrrRR/..rrR/..rrR/...R/...R')


def star():
    return motif('.....gg/.....wg/....gwgg/....gggg/wwgggggggggG/.gggggggggG/..ggggggGG/'
                 '...ggggGG/...ggggGG/..ggg..gGG/..gG....GG')


def flame():
    return motif('.....r/....rr/....rrr/...grrr/...grrrr/.rggggrr.r/rgggpggrrR/rggpwpgrrR/'
                 'rggpwpggRR/.rgpppgRR/.RgggggRR/..RRRRRR')


def sword():
    return motif('..........wi/.........wiI/........wiI/.......wiI/......wiI/.g...wiI/'
                 '.gg.wiI/..ggII/...gg/..b.gg/.b...g/g')


def axe():
    return motif('..ii/..wii/.wiiii..b/wiiiiIbbB/iiiiiIb/.iiiIb/..IIbb/....bbB/.....bbB/......bbB/.......bbB/........bbB')


def hand():
    return motif('....p/..p.w.p/..p.p.p.P/..p.p.p.P/..p.p.p.P/p.ppppppP/wpwpppppP/.pppppppP/'
                 '.pppppppP/..pppppP/...PPPP/...gggg')


def cloud():
    return motif('....iii/...wiiii/..wwiiiii/.wiiiiiiiII/wiiiiiiiiiiI/iiiiiiiiiiiI/.IIIIIIIIII')


def moon():
    return motif('....ggg/..wggg/.wggg/.wgg/ggg/ggg/ggg/gggG/.gggG.....g/.ggggGGGGgG/..ggggggGG/....GGGG')


def lens():
    return motif('..gggg/.wgaagg/gawwaaaG/gawaaaaG/gaaaaaaG/gaaaaaaG/.ggaaGGb/..GGGG.bb/.......bbB/........bbB/.........bbB/..........BB')


def check():
    return motif('..........ss/.........ssS/........ssS/.......ssS/ss....ssS/wss..ssS/.sssssS/..sssS/...SS')


def cross():
    return motif('hr......rr/rhr....rrR/.rrr..rrR/..rrrrrR/...rrrR/...rrrR/..rrrrrR/.rrR..rrR/rrR....rrR/rR......rR')


def leaf():
    return motif('.......sss/....sssssS/..ssswsssS/.ssswsssSS/.sswssSsSS/sssssSsSS/ssssSsSS/sssSsSS/ssSSS/S')


def coin():
    return motif('...gggg/.wggggggG/.ggGGGGgG/ggGggggGgG/ggGgwwgGgG/ggGggggGgG/.ggGGGGgG/.gggggggG/...GGGG')


def bread():
    return motif('.......gggg/.....gggBggG/...gggBggBgG/..ggBggBgggG/.ggggBggggG/gggBggggGG/gwggggGG/ggggGG/.GGG')


def quill():
    return motif('........wwpp/......wwpppP/.....wwppppP/....wwpppPP/....wppP/....ppppPP/...wppPP/..wppP/..pP/.G/G')


def anvil():
    return motif('wwwwwwiiiiiii/.iiiiiiiiiiiI/..IIIiiiiiiI/.....IIIIII/......iiiI/......iiII/.....iiiIII/....iiiiiiiI/....IIIIIIII')


def village():
    return (Tile().stamp(8, 2, '...g/..ggG/.ggggG/ggggggG/.wpppP/.wp#pP/.wp#pP/.wpppP/.PPPPP')
            .stamp(1, 4, '....r/...hrR/..hrrrR/.hrrrrrR/rrrrrrrrR/.wpppppP/.wp##ppP/.wp##ppP/.Pp##ppP'))


def thought():
    return (Tile().stamp(2, 2, '....www/.ww.wppp/.wwpppppwww/wppppppppppP/wppppppppppP/'
                              '.pppppppppP/..ppppppPP/....PPP')
            .stamp(5, 11, 'wp').stamp(2, 13, 'p'))


def tiles():
    return {
        'CONVERSATIONS': speech(),
        'STORIES': book(),
        'INFORMATION': motif('...ggg/...wgG/...GGG//.ggggG/...ggG/...ggG/...ggG/...ggG/...ggG/.ggggggG'),
        'RELATIONSHIPS': paired(),
        'ACTIVITIES': motif('.wwwwwwwww/wpppppppppP/wp##ppp##pP/wp##ppp##pP/wpppppppppP/wpppp#ppppP/'
                            'wpppp#ppppP/wpppppppppP/wp##ppp##pP/wp##ppp##pP/ppppppppppP/.PPPPPPPPP'),
        'ACTIONS': motif('....bbbb/...g....B/...b....B/.gggggggggg/gbbbbbbbbbbB/bbbbbbbbbbbB/'
                         'BbbbbggbbbbB/b####wg####b/bbbbbGGbbbbB/bbbbbbbbbbbB/.BBBBBBBBBB'),
        'WORK': hammer(),
        'QUESTS': scroll(),
        'CHAT_BUBBLES': motif('.wwwwwwwww/wpppppppppP/wpppppppppP/wpp#p#p#ppP/wpppppppppP/ppppppppppP/.PPPPppPPP/......pp/.......p'),
        'CRIME': scales(),
        'STANDING': crown(),
        'FAMILY_TREE': motif('....gggg/....gwgg/....ggGG/.....bb/.bbbbbbbbbb/.b...bb...b/.b...bb...b/sss.ssss.sss/sss.ssss.sss/SSS.SSSS.SSS'),
        'SOCIAL_JOURNAL': journal(),
        'CAMPFIRE_NIGHT': flame().stamp(2, 11, 'bb......bb/..bbbbbb/bb......bb'),
        'TOWNSTEAD_LANTERN': motif('...gggg/...g..G/..ggggGG/.GGGGGGGG/..bwwwwB/..bwgggB/..bwgggB/..bwgggB/..bggggB/.gggggggG/.GGGGGGGG'),
        'GROUP': trio().paint(5, 10, 'aaaaaa/aaaaaa/AAAAAA'),

        # Tales, gifts and conversation starters
        'JOKE': motif('...gggggg/.wgggggggg/gggggggggggG/ggg##gg##ggG/gggggggggggG/'
                      'gg#gggggg#gG/ggg######ggG/.ggggrrgggG/..ggggggGG/...GGGGGG'),
        'LOCATION': pin(),
        'RUMORS': motif('...ppppp/..pwwwwwp/.pwpppppP/.ppp###ppP/.ppP..#ppP/.pp..pppP/'
                         '....pppP/...pppP/...ppP/..pppP/..ppP'),
        'STORY': book().paint(8, 9, 'rr/rr/rR/rR/r'),
        'MIND': thought(),
        'HEART': heart(),
        'GIFT': motif('.ggg....ggg/.g..g..g..G/..GGggggGG/hrhrrggrrrrr/rrrrrggrrrrR/.RRRRggRRRR/'
                      '.rrrrggrrrR/.rrrrggrrrR/.rrrrggrrrR/.rrrrggrrrR/.RRRRGGRRRR'),
        'TRADE': coin().stamp(1, 10, 'wggggg/gggggG/GGGGGG').stamp(8, 9, '.ss./swsS/sssS/.SS'),
        'JOKE_CREATIVE': motif('...gggggg/..wggggggG/.wgwwgggggG/ggwwgggggggG/ggwggggggggG/'
                               '.gggggggggG/..gggggggG/...gggggG/....iiii/....IIII/.....II'),
        'JOKE_ANIMAL': motif('gbb......bbg/bbbb....bbbB/bbpbbbbbbpbB/.bgbbbbbbgB/.bb#bbbb#bB/'
                             '.bbbbbbbbbB/.bbpp##ppbB/..bppppppB/...pppppP'),
        'JOKE_MONSTER': motif('p..........p/pp........pp/.ppsssssspp/.sssssssssS/.s##ssss##S/.sssssssssS/'
                              '.s########S/..sww##wwS/..swwsswwS/...SSSSSS'),
        'STORY_EXPLORE': motif('....ppp/wwwpwwwppppp/wpsspppPwwwP/wpSssppPpppP/wpSspapPprpR/'
                               'wppPapapppRp/wpPpaapPprpR/ppPpaaPppppP/PPPPppPpPPPP/....PPP'),
        'STORY_NETHER': motif('IIIIIIIIII/IkVVVVVVkI/IkVvvvvVkI/IkVvVVvVkI/IkVvVVvVkI/IkVvVVvVkI/'
                              'IkVvVVvVkI/IkVvvvvVkI/IkVVVVVVkI/kkkkkkkkkk').stamp(1, 11, 'rrggg/gggrrrggg'),
        'STORY_DRAGON': motif('i.....i/.II...II/.kIkkkIk/kkkkkkkkk/kvvkkkvvk/kkkkkkkkk/.kkkkkkkkkkk/'
                              '..kkkkkkkk#k/..k..w...w/..kkkkkkkk/..IIIIIIII'),
        'STORY_WITHER': motif('....IIII/....kkkk/III.kppk.III/kkk.kkkk.kkk/pkp.kIIk.pkp/kkk..kk..kkk/'
                              '.IIIIIIIIII/.....kk/...IIIIII/.....kk/....IIII/.....k'),
        'BABBLE': motif('..wwwwwwww/.wppppppppP/wppp###ppppP/wpp#ppp#pppP/wppppp#ppppP/'
                        'wpppp#pppppP/pppppppppppP/.pppp#ppppP/..PPPPPPPP/....pp/...p'),

        # Orders and professions
        'FOLLOW': Tile().stamp(2, 6, '.pp/wpP/ppP/ppP/.p//.PP/.PP').stamp(9, 2, '.pp/wpP/ppP/ppP/.p//PP/PP'),
        'STAY': hand(),
        'HOME': motif('.....gg/....gggG/...gggggG/..gggggggG/.gggggggggG/gggggggggggG/'
                      '.PPPPPPPPPP/.wppppppppP/.wppbbbbppP/.wppb##BppP/.wppb##BppP/.Pppb##BppP'),
        'ARMOR': motif('.iii....iii/wiiii..iiiiI/wiiiiiiiiiiI/wiIiiiiiiIiI/IIiiiiiiiiII/'
                       '..iiIiiIii/..iiiiiiiI/..iiiiiiiI/..iIIIIIII/..bbbgGbbB'),
        'HORSE': motif('..b...b/..gbbbB/..bbbbbBB/.bb#bbbbBB/.bbbbbbBbB/bbbggbbBbB/ppgbbbbBbB/'
                       'pPgb.BbbbbB/.BB..BbbbbB/.....BbbbbbB/....BbbbbbbB'),
        'INVENTORY': motif('.gggggggggg/gbbbbbbbbbbG/gbbbbbbbbbbG/GBBBBiIBBBBG/kkkkkiIkkkkk/'
                           'gbbbbIIbbbbG/gbbbbbbbbbbG/gbbbbbbbbbbG/GBBBBBBBBBBG/GGGGGGGGGGGG'),
        'PICK_UP': motif('.....gg/....gwgg/...gggggG/..gg.gg.GG/.....gg/.....gg/.....GG//'
                         'bb........bb/bb........bB/bbbbbbbbbbbB/BBBBBBBBBBBB'),
        'MOVE_BOOTS': Tile().stamp(8, 2, 'gggg/bbbB/bbbB/bbbB/bbbbbB/BBBBBB').stamp(2, 5, 'ggggg/bbbbB/bbbbB/bbbbB/bbbbbbb/bbbbbbbB/BBBBBBBB/BB.BBBBB'),
        'EXECUTE_AXE': axe().paint(2, 5, 'rrr/.rr'),
        'PARDON_DOVE': motif('....w/w...ww/ww..wwp/.wwpwwp..www/.wwwwwpp.wwg/..wwwwwwwwp/'
                             '..wppppppp/...pppppp/..wwpp/.www/ww'),
        'PROFESSIONS_BADGE': shield().paint(4, 5, 'GGGGGGGG/gggggggg/...BB/...BB/...BB/...BB'),
        'PROF_NONE': motif('....iii/...wiiiI/...iiiiI/....III//..iiiiiii/.iiiiiiiiI/iiIIIIIIIII/iI.......II')
                     .stamp(8, 8, 'r...r/.r.r/..r/.r.r/r...r'),
        'PROF_GUARD': shield().paint(7, 4, 'ww/wi/wi/wi/wi/gg/BB').paint(5, 9, 'gggggg'),
        'PROF_ARCHER': motif('...gg/...i.gG/...i..gG/...i...G/...i....G.g/gggiiiiiiiiG/...i....G.g/'
                             '...i...G/...i..gG/...i.gG/...gg'),
        'SETHOME_PIN': pin().stamp(8, 8, '..g/.ggG/ggggG/.p#P/.p#P'),
        'SETWORKPLACE_SIGN': motif('.....bb/wggggggggg/gbbbbbbbbbb/gbBBBBBBbbbB/gbbbbbbbbbb/BBBBBBBBBB/.....bb/.....bB/.....bB/.....bB/.....BB'),

        # Header, navigation, chores and contracts
        'UTIL_HEART': heart(),
        'UTIL_PEOPLE': people(),
        'UTIL_HISTORY': clock(),
        'UTIL_SETTINGS': gear(),
        'BACK': motif('....gg/....gg/..wwgg/..gggg/wggggggggggg/gggggggggggg/gggggggggggG/ggggGGGGGGGG/..gggG/..gggG/....gG/....GG'),
        'LOCKED': motif('...iiii/..wi..iI/..i....I/..i....I/.gggggggg/wggggggggG/gggg##gggG/'
                        'gggg##gggG/gggg##gggG/gggggggggG/.GGGGGGGG'),
        'NEW_STAR': star(),
        'GOHOME_DOOR': motif('ggggggggg/gbbbbbbBG/gbBBBBbBG/gbBbbbBBG/gbBbbbBBG/gbBBBBbBG/'
                             'gbbbbbggG/gbBBBBbBG/gbBbbbBBG/gbBbbbBBG/gbBBBBbBG/GBBBBBBBG'),
        'WORK_FISHING': motif('....aa/.....aa/...iaaaaI..a/.wiaaaAaaa.a/ia#aaaAaaaaA/iaaaaaAaaa.A/'
                              '.iaaaAaAI..A/...AAAAA/.....AA'),
        'WORK_HARVESTING': motif('.....gg/..gg.gg.gg/..gg.gg.gg/...ggggg/..gg.gg.gg/..gggggggg/'
                                 '...ggggg/.....GG/.ss..GG..ss/..ss.GG.ss/...ssGGss/.....GG'),
        'WORK_HUNTING': motif('..pp...pp/.wppp.pppP/.pppP.pppP/..PP...PP/p.........p/pp..ppp..pp/'
                              'PP.wpppP.PP/..wpppppP/.wpppppppP/.ppppppppP/..PP...PP'),
        'WORK_CHOPPING': axe(),
        'STOP_WORKING': motif('...rrrrrr/..hrrrrrrR/.hrrrrrrrrR/rrrrrrrrrrrR/rrwwwwwwwwrR/'
                              'rrpppppppprR/rrrrrrrrrrrR/.rrrrrrrrrR/..rrrrrrRR/...RRRRRR'),
        'HIRE': coin().stamp(9, 9, '..s/..s/sssss/..S/..S'),
        'HIRE_LONG': scroll().stamp(8, 8, '.gggg/gggggG/ggwggG/gggggG/.GGGG'),
        'APOLOGIZE': motif('....p.p/....p.p/...wp.pP/...wp.pP/...wp.pP/..pwp.pPp/..pwp.pPp/'
                           '.ppP...PpP/.ppP...PpP/aaA.....AaA'),

        # Gestures and family
        'RPS_HAND': motif('.pp.pp/wpPwpPpp/wpPwpPppP/ppPppPppPp/ppppppppPpP/..ppppppppP/.wppppppppP/'
                          '.ppppppppP/..PPPPPPP/...aaAAA'),
        'HUG': paired().stamp(1, 8, 'p...........p/wp.........pp/.ppp.....ppP/..ppppppppP/....PPPPP'),
        'KISS': motif('...rr..rr/..rhrrrrrR/.rhrrrrrrrR/rrrrRRRRrrrR/.RRR####RRR/..rrrrrrrR/...rrrrRR/....RRRR'),
        'FLIRT': heart().stamp(10, 1, '..g/..g/ggwgg/..g/..g'),
        'RPS_ROCK': motif('....iiii/..wwiiiiII/.wiiiiiiiII/iwiiiiiiIII/iiiiiiiIIIIi/iiIIIIIIIIII/.IIIIIIIIII'),
        'RPS_PAPER': motif('wwwwwww/wpppppPw/wpppppPpw/wpppppPPPP/wppppppppP/wppppppppP/'
                            'wppppppppP/wppppppppP/wppppppppP/wppppppppP/wppppppppP/pppppppppP'),
        'RPS_SCISSORS': motif('w........i/wi......iI/.wi....iI/..wi..iI/...wiiI/....gg/...iIIi/'
                               '.rrI..Irr/r..r..r..r/r..r..r..r/.RR....RR'),
        'GREET_WAVE': hand().stamp(12, 2, '.g/g').stamp(13, 5, 'gg'),
        'SHAKE_HAND': motif('aa........ii/aaa.pppp.iii/aaappppppiii/aa.pppPPppii/aa.pPpppppii/'
                             '..ppppPppP/...ppPppP/....pppP/.....PP'),
        'PROCREATE': motif('...pppp/..pwwppP/.pwpbbppP/.pppppppP/.pp#pp#pP/.ppprrppP/'
                            '.aaPPPPaa/..aaaaaA/..aAAaaA/...aaaA/....AA'),
        'WEDDING_RINGS': (Tile().stamp(2, 4, '..ggg/.g...g/w.....g/g.....g/g.....g/.g...G/..GGG')
                          .stamp(7, 6, '..ggg/.g...g/w.....g/g.....g/g.....g/.g...G/..GGG').paint(8, 4, '.wi/..I')),
        'ADOPT': people().stamp(9, 9, '.s.s/sssss/sssss/.sss/..S'),
        'DIVORCE_PAPERS': scroll().stamp(5, 6, 'r...r/.r.r/..r/.r.r/r...r'),
        'DIVORCE_INITIATE': heart().paint(6, 4, '..#/..#/.#/#/###/..#/.#/#'),
        'US_TWIN_HEARTS': Tile().stamp(1, 4, '.rr.rr/rhrrrrR/rrrrrrR/.rrrrR/..rrR/...R').stamp(8, 6, '.gg.gg/gwggggG/ggggggG/.ggggG/..ggG/...G'),
        'FAMILY_HEARTH': motif('gggggggggggg/BBBBBBBBBBBB/.iiIIIIIIiI/.ii......iI/.iI..r...iI/'
                               '.iI..rr..iI/.iI.rgrr.iI/.iIrgwgrriI/.iI.rgrr.iI/iiiiiiiiiiii/IIIIIIIIIIII'),

        # Village and realm
        'CHITCHAT_MUG': mug(),
        'DAY_SUN': motif('.....gg/.g...gg...g/..g......g/....gggg/...gwgggg/gg.gggggG.gg/'
                         'gg.gggggG.gg/...ggggGG/....GGGG/..g......g/.g...gg...g/.....gg'),
        'FOOD_BREAD': bread(),
        'WEATHER_CLOUD': cloud(),
        'SEASON_LEAF': leaf(),
        'ROUTINE_WATCH': clock().stamp(6, 1, 'gggg/.GG'),
        'PROFESSION_ANVIL': anvil(),
        'WORK_OFFER': hammer().stamp(1, 9, '.gggg/wggggG/ggGggG/gggggG/.GGGG'),
        'VILLAGE_ROOFS': village(),
        'PEOPLE_TRIO': trio(),
        'LAUREL_STANDING': motif('..s......s/.ss......ss/.s........s/ss..s..s..ss/.ss.s..s.ss/'
                                 '..s.s..s.s/.ssss..ssss/...ss..ss/..ssssssss/.....ss/....s..s'),
        'NEIGHBOUR_GATE': motif('.g........g/gbb......gbb/gbb......gbb/BBBBBBBBBBBB/gbbb.bB.bbbB/'
                                'gbbb.bB.bbbB/gbbb.bB.bbbB/BBBBBBBBBBBB/gbbb.bB.bbbB/GBB......GBB'),
        'COURT_GAVEL': motif('....gg/....bbb/...bbbbb/..bbbbbgg/.ggbbbGG/..ggb..gb/........bb/.........bb/'
                             '..........bb/ggggggg/bbbbbbbB'),
        'NOBLE_HOUSE': motif('wggggggggggG/.rrrrrrrrrR/.rrrrrrrrrR/.rrrrggrrrR/.rrrggggrrR/.rrggggggrR/'
                             '.rrrggggrrR/.rrrrggrrrR/.rrrrrrrrrR/..rrrrrrrR/...rrrRRR/.....RR'),
        'REALM_CASTLE': motif('i.i......i.i/iii......iii/iii.i..i.iii/.iIiiiiiiiI/.iIiiiiiiiI/'
                              '.iIi#ii#iiI/.iIiiiiiiiI/.iIiI##IiiI/.iIiI##IiiI/iiIiI##IiiII/IIII####IIII'),
        'GUILD_SEAL': motif('...gggg/..wggggG/.wggrrggG/.ggrrrrgG/.ggrrrrgG/.gGgrrgGG/..GGGGGG/'
                            '...rrrr/...rRRr/..rr..rr/..r....r'),

        # Personal questions and events
        'REALM_COURT': motif('.....gg/...gggggg/.gggggggggg/wwpppppppppp/PPPPPPPPPPPP/.wp..wp..wp/'
                             '.wp..wp..wp/.wp..wp..wp/.wp..wp..wp/.PP..PP..PP/pppppppppppp/PPPPPPPPPPPP'),
        'EVENTS_BELL': bell(),
        'NOTICED_SPYGLASS': motif('........wg/.......gwgG/......bGgggG/.....bbBGggG/....gbbbBGG/'
                                  '...ggGbbB/..bbgGGB/.gbbbG/ggGbB/.GGG/..G'),
        'SHARED_HISTORY': book().stamp(6, 6, '.rr.rr/rhrrrrR/rrrrrrR/.rrrrR/..rrR/...R'),
        'LIFE_QUILL': quill(),
        'DREAMS_MOON': moon().stamp(10, 2, '.w/www/.w'),
        'FEARS_SHADOW': motif('....vvv/...vVVVV/..vVVVVVV/.vVVkkkVVV/.vVkkkkkVV/.vkrkkkrkV/'
                              'vVkkkkkkkVV/vVkkkkkkkVV/vVVkkkkkVVV/VVVVkkkVVVV/VV..VVV..VV'),
        'HOPES_SPROUT': motif('.......ssss/ss....ssswS/swss.ssssS/sssss.ssS/.sssSs/..SS.s/.....s/.....s/'
                              '.....S/..bbbbbbb/.BBBBBBBBB'),
        'FEELINGS_FLAME': flame(),
        'REGRETS_HOURGLASS': motif('gggggggggg/BBBBBBBBBB/.w......i/.iggggggi/..iggggi/...iggI/'
                                   '....g/...i..I/..i.gg.i/.iggggggi/gggggggggg/BBBBBBBBBB'),
        'SECRET_KEY': motif('.......gggg/......wg..gG/......g....G/......g....G/......gg..gG/'
                            '.....ggGGGG/....ggG/...ggG/..ggGg/.ggG.gG/ggGg/...G'),
        'INTERESTS_LYRE': motif('gg......gg/g.g....g.G/g..gggg..G/g..p..p..G/g..p..p..G/g..p..p..G/'
                                '.g.p..p.G/.ggp..pgG/..gggggG/....GG/..gggggG'),
        'VALUES_COMPASS': clock().paint(4, 4, 'pppppppr/ppppprr/pppprrr/ppprrrp/ppiiiipp/piiipppp/iiipppp/ippppp'),
        'PLAYER_HELM': motif('...iiii/..wiiiiI/.wiiiiiiI/wiiiiiiiiI/iiiiiiiiii/iiIIIIIIii/'
                             'giiggggiig/i...ii...I/i...ii...I/i...ii...I/iI......II'),
        'ORIGIN_ROOTS': motif('....s..s/..s.s..s.s/...ss..ss/....ssss/.....bb/.....bb/....bbbB/'
                              '...bb..BB/.bbb.bb.BBB/b...b..B...B/....b..B'),
        'CHILDREN_STAR': star().paint(6, 6, '#..#/.rr'),

        # Relationships, Townstead and response verbs
        'FIRST_MET': speech().stamp(9, 9, '.rr.rr/rhrrrR/.rrrR/..r'),
        'FUTURE_HORIZON': motif('.....g/.g...g...g/..g.....g/....ggg/...gwggg/..wgggggG/.ggggggggG/'
                                'ppppppppppp/....aaA/..aaaaaaaA/....AAA'),
        'WORRIES_CLOUD': Tile().stamp(2, 3, '....iii/..wiiiiii/.iiiiiiiiiI/iiiiiiiiiiiI/.IIIIIIIIII')
                         .stamp(4, 9, '.a..a..a/a..a..a//.a..a..a/a..a..a'),
        'MEMORIES_ALBUM': journal().stamp(6, 4, 'wwwwww/waaaaP/waasAP/wasssP/wwwwwP'),
        'WELLBEING_POTION': motif('....bb/...wiii/....wi/....wi/...wiii/..wiiiiI/.waaaaaaI/'
                                  '.aawaaaaA/.awaaaaaA/.aaaaaaaA/..aaaaAA/...AAAA'),
        'DAILY_SUNDIAL': motif('..g/.ggg/ggwgg/.ggg/..g.....i/.......ii/......iii/.....iiii/'
                               '.pppppppppp/PPPPPPPPPPPP/....pPP/..pppppPP'),
        'MASTERY_HAMMER': hammer().stamp(10, 1, '..g/..g/ggwgg/..g/..g'),
        'AGE_OAK': motif('....sss/..sswsss/.sswsssssS/.sssssssss/ssssssssssS/ssssssSsssS/.SSSsbsSSS/'
                         '...bbBb/....bB/....bB/....bB/..bbbbbB'),
        'ROOTS_GOLD': motif('...ggggg/..ggwwwgG/.ggggggggG/..GGgggGG/....gbG/....gbG/..ggggggG/'
                            '.g..ggG..G/g..g..G...G/..g....G/..g....G'),
        'CALENDAR_PAGE': motif('..ii....ii/rrIIrrrrIIrR/rrrrrrrrrrrR/RRRRRRRRRRRR/wppppppppppP/'
                               'wpBBpBBpBBpP/wpBBpBBpBBpP/wppppppppppP/wpBBpBBprrpP/wpBBpBBprrpP/pppppppppppP'),
        'VERB_ENCOURAGE': motif('....ss/...swsS/..swsssS/.swssssss/swsssssSsS/...sssS/...sssS/...sssS//...SSSS'),
        'VERB_ASK': motif('..gggg/.wggggG/wg....gG/gg....gG/.....ggG/....ggG/...ggG/...GG//...gg/...GG'),
        'VERB_LENS': lens(),
        'VERB_COMFORT': heart().stamp(2, 10, 'p.......pp/wppppppppP/.PPPPPPPP'),
        'VERB_CHALLENGE': sword().stamp(2, 2, 'wi/.wi/..wi/...wi/....wi/.....wi...g/......wi.g/.......gg/......g.bb/.....g...bb/..........G'),
        'VERB_PRAISE': motif('....pp/....wp/....wp/...wpP/..pppppppp/..ppppppppP/aa.ppppppP/'
                             'aa.pppppppP/aa.ppppppP/AA.PPPPPP'),
        'VERB_PROMISE': motif('....pppp/....p..P/....p..P/.pppppppppp/.p..PPPP..P/.p........P/.ppp....ppP/'
                               '...pppppp/...P....P/...P....P/...PPPPPP'),
        'VERB_PLAN': motif('ppp.....ppp/wppp...pppP/wpppP.ppppP/wpspPppprrP/wpspPppprrP/'
                           'wpssPpppppP/wpppPpppapP/wpppPppaapP/ppp.PppapPP/....PPP'),
        'VERB_ACCEPT': check(),
        'VERB_DECLINE': cross(),
        'VERB_LEAVE': motif('ppppppp/p.....P/p.....P/p.......g/p........gg/p..ggggggggg/'
                            'p..ggggggggg/p........GG/p.......G/p.....P/p.....P/PPPPPPP'),
        'QUEST_READY': scroll().stamp(7, 8, '......s/.....ss/s...ss/ss.ss/.sss/..S'),
        'QUEST_ACTIVE': scroll().stamp(9, 6, 'gg/gg/gg/gg/gg//gg'),
        'QUEST_COMBAT': sword(),
        'QUEST_PROJECT': motif('....iiiiii/...wiiiiiiI/....IIIIII/iiiiii..bb/wiiiiiI.bb/'
                               'IIIIIII.bb/....iiiiiB/....wiiiiI/iiii.IIIIII/iiiiI...BB'),
        'CRIME_PURSE': motif('..bb.b.bb/...bbbbB/..gggggg/...bbbbB/..gbbbbbB/.gbbbbbbbB/gbbbggbbbbB/'
                             'gbbggGGbbbB/bbbggGGbbbB/bbbbGGbbbbB/.bbbbbbbbB/..BBBBBBB'),
        'CRIME_SHACKLES': motif('.iii....iii/i...i..i...I/i...i..i...I/i...i..i...I/.III....III/'
                               '..i......i/..i..ii..i/...ii..ii/.....II'),
        'CRIME_QUILL': quill().stamp(2, 10, 'gggg/.kk/IIII/kkkk'),
        'CRIME_JAIL': motif('.iiiiiiiiii/IIIIIIIIIIII/.i..i..i..i/.i..i..i..i/.i..i..i..i/.i..i..i..i/'
                           '.i..i..i..i/.i..i..i..i/.i..i..i..i/IIIIIIIIIIII/.iiiiiiiiii'),
        'CRIME_MASK': motif('ii........ii/iiii....iiii/IIiiIIIIiiII/IkkIIkkIIkkI/I###IkkI###I/.k##kkkk##k/'
                           '.kkkIkkIkkk/..kk....kk'),
        'CRIME_LOCKPICK': motif('.........ii/........i.iI/.......i/......i/.....i/....i/...bb/..gbB/.gbB/gbB/BB'),
        'CRIME_BADGE': shield().paint(5, 5, '..gg/..gg/gggggg/.gggg/.g..g'),
        'CRIME_COIN': coin(),
        'CRIME_STOP': motif('...rrrr/..hrrrrR/.hrrrrrrR/rrrrrrrrrR/rrwwwwwwrR/rrpppppprR/'
                            'rrrrrrrrrR/.rrrrrrrR/..rrrrRR/...RRRR'),

        # Presentation drawer
        'SET_STYLE': motif('...ppppp/..wpppppP/.wprrppppP/wpprrppssP/wppppppssP/ppggpppppP/'
                           'ppggpppPP/.pppppP/..ppppp/....PPP').stamp(8, 6, '....bb/...bb/..bb/.ii/ii'),
        'SET_CAMERA': motif('...iiii/...iIII/.iiiiiiiiii/wiiiiGGiiiiI/iiiGaaaGiiiI/iiiGawaGiiiI/'
                            'iiiGaaaGiiiI/iiiiGGGiiiiI/IIIIIIIIIIII'),
        'SET_HUD': motif('iiiiiiiiiiii/i..........I/i..........I/i..........I/i..........I/'
                         'i..........I/i.gg.gg.gg.I/i.GG.GG.GG.I/IIIIIIIIIIII'),
        'SET_AUTO': motif('....gggg/..gggggggg.g/.gg.....gggG/gg.......ggG/g...p/g...ppp/g...pppp/g...ppp...g/gg..p.....g/.gg......gG/..gggggggG/....GGGG'),
        'SET_SCALE': motif('.......gggg/........ggG/.......gg.G/......gg..G/.....gg/....gg/'
                           '...gg/g.gg/gGG/gggg'),
        'SET_SPEED': motif('g...g...g/gg..gg..gg/ggg.ggg.ggg/gggGgggGgggG/ggg.ggg.ggg/gg..gg..gg/g...g...g'),
        'SET_MOTION': motif('..gg/wwgggggggggG/..GG//........gg/wwgggggggggG/........GG//....gg/wwgggggggggG/....GG'),
        'SET_HINTS': motif('.iiiiiiiiii/iIIIIIIIIIII/iIppIppIppII/iIIIIIIIIIII/iIppIppIppII/iIIIIIIIIIII/'
                           'iIIppppppIII/.IIIIIIIIII'),
        'SET_VOLUME': motif('.....i...g/....wi....g/...wiI.g...g/iiiiiI..g..g/iwiiiI..g..g/iiiiiI..g..g/'
                            'IIIiiI..g..g/...iiI.g...g/....iI....g/.....I...g'),
        'SET_SPEECH': motif('.wwwwwwwww/wpppppppppP/wpppp#ppppP/wpp#p#p#ppP/wp#p###p#pP/wpp#p#p#ppP/ppppp#ppppP/.PPPPPPPPP/..pp/..p'),
        'SET_MUTE': motif('.....i/....wi/...wiI...r..r/iiiiiI....rr/iwiiiI....rr/iiiiiI...r..r/IIIiiI/'
                          '...iiI/....iI/.....I'),
        'SET_RESET': motif('....gggg/g.gggggggG/ggg......gG/wg........gG/ggggg.....gG/..........gG/'
                           '..........gG/.g.......gg/.gg.....ggG/..gggggggG/....GGGG'),
        'VERB_EYE': motif('....pppp/..wwwaawwP/.wppaaaaapP/wppaaw##aapP/pppaa###aapP/.pppaaaaapP/'
                          '..pppaappP/....PPPP'),
        'VERB_THANKS': motif('....rr.rr/...rhrrrrR/...rrrrrrR/....rrrrR/.....rrR/......R/pp........pp/wpp......ppP/.pppp..pppP/..pppppppP/...PPPPPP'),
    }


def generate_icons():
    # In CinematicTextures.Icon order. Keep every texel pair identical so
    # either nearest-neighbour sample at a half-size boundary is correct.
    atlas = Image.new('RGBA', (256, 256))
    art = tiles()
    assert len(art) == 160
    for n, tile in enumerate(art.values()):
        atlas.paste(tile.image, (n % 16 * 16, n // 16 * 16))
    return atlas.resize((512, 512), Image.Resampling.NEAREST)


def generate_stat_icons():
    # Independently drawn at 12px. The two-pixel gutter is outside tightU/V.
    stats = {
        'HEALTH': '.rrr..rrr/rhrrrrrrrR/hrrrrrrrrR/rrrrrrrrRR/.rrrrrrRR/..rrrrRR/...rrRR/....RR',
        'HUNGER': '.....ggg/....gbbbb/...gbbbbB/...gbbbbB/...bbbbBB/..p.BBBB/.wp/ppp/.p',
        'THIRST': '...aa/...aa/..aaaA/.awaaaA/.awaaaA/awaaaaaA/aaaaaaaA/.aaaaaA/..AAAA',
        'ENERGY': '....ggg/...wgg/..wgg/.gggg/gggggggg/GGGggggG/...ggG/..ggG/..gG/.G',
        'TEMPERATURE': '..ii/.i..I/.i..I/.irrI/.irrI/.irrI/ihrriI/irrrrI/.IIII',
        'SCHEDULE': '...gggg/.ggwwwwgg/.gw#ppppG/gwp#pppppG/gwp###pppG/gwpppppppG/.gppppppG/.ggppppGG/...GGGG',
        'FARMER': '...gg/gg.gg.gg/.gggggg/gg.gg.gg/.gggggg/...GG/s..GG..s/.ssGGss/...GG',
        'COOK': '...w.w/..w.w//....gg/.iiiiiiii/IIIIIIIIII/.gbbbbbB/.gbbbbbB/..BBBBB',
    }
    atlas = Image.new('RGBA', (128, 16))
    for n, rows in enumerate(stats.values()):
        tile = motif(rows).image
        assert all(2 <= v <= 14 for v in tile.getbbox())
        atlas.paste(tile, (n * 16, 0))
    return atlas


def signal_tiles():
    """Keep in SignalGlyphs.ORDER. Broad marks survive the 9px bitmap font."""
    return {
        'general': Tile().stamp(2, 3, '.wwwwwwwwww/wppppppppppP/pppppppppppP/pp##p##p##pP/'
                                    'pp##p##p##pP/pppppppppppP/.PPpppPPPPP/..ppp/..pp/..p'),
        'romance': heart(),
        'friendship': people(),
        'family': trio(),
        'follow_up': motif('....gg/...ggg/..ggg/.gggggggggg/wggggggggggG/gggggggggggG/'
                           '.ggg.....ggG/..ggg....ggG/...ggg...ggG/....g...ggG/.......GGG'),
        'concern': motif('..gggggg/.wggggggG/wggggggggG/gg##gg##gG/gg##gg##gG/gggggggggG/'
                         'ggg####ggG/gg#gggg#gG/.gggggggG/..GGGGGG'),
        'gratitude': star(),
        'news': bell(),
        'work': hammer(),
        'quest': scroll(),
        'food': bread(),
        'drink': motif('....aa/....aa/...aaaA/..waaaaA/.awaaaaaA/.awaaaaaA/awaaaaaaaA/awaaaaaaaA/'
                       'aaaaaaaaaA/.aaaaaaaA/..AAAAAA'),
        'rest': moon(),
        'temperature': motif('..iiii/.iw..iI/.iw..iI/.iw..iI/.i.rrI/.i.rrI/.i.rrI/.irrrI/'
                             'iihrrrII/irrrrrrI/irrrrrrI/.IrrrrI/..IIII'),
        'warning': motif('.....gg/....wggG/....gggG/...gg##gG/...gg##gG/..ggg##ggG/..ggg##ggG/'
                         '.gggggggggG/.gggg##gggG/ggggg##ggggG/GGGGGGGGGGGG'),
    }


def control_glyphs():
    # White masks inherit the text colour (including disabled and hover tints).
    def mask(rows):
        image = Image.new('RGBA', (8, 8))
        for y, row in enumerate(rows.split('/')):
            for x, c in enumerate(row):
                if c == 'X':
                    image.putpixel((x, y), (255, 255, 255, 255))
        return image

    up = mask('//...XX/..XXXX/.XX..XX/XX....XX')
    left = mask('/...X/..XX/.XX/XX/.XX/..XX/...X')
    right = left.crop((0, 0, 4, 8)).transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    glyphs = [up, up.transpose(Image.Transpose.FLIP_TOP_BOTTOM), left, right,
              mask('/.XX..XX/XXXXXXXX/XXXXXXXX/.XXXXXX/..XXXX/...XX'),
              mask('//......XX/.....XX/XX..XX/.XXXX/..XX'),
              mask('/XX/XX/XX/XX//XX'), mask('/.XXX/X..XX/...XX/..XX//..X')]
    strip = Image.new('RGBA', (8 * len(glyphs), 8))
    for n, image in enumerate(glyphs):
        strip.paste(image, (8 * n, 0))
    return strip
