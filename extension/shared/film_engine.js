/**
 * Streamwise Companion — Personal Film Graph & Matching Engine
 * Universal module: works in Chrome MV3 service worker (importScripts),
 * content scripts, Side Panel, Node.js tests, and dannyschmidgall.com web demo.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  }
  root.StreamwiseEngine = api;
})(typeof globalThis !== 'undefined' ? globalThis : this, function () {
  'use strict';

  const DEFAULT_CONFIG = {
    seedUrl: 'https://dannyschmidgall.com/assets/streamwise_seed.json',
    podcastUrl: 'https://dannyschmidgall.com/assets/podcast_titles.json',
    ledgerUrl: 'https://script.google.com/macros/s/AKfycbzsbZfiDbXXGJunAmJX2xb9OtpnigwVl69M6qbBQ5bNBuyAdj6TtkW-LflbSxSFJJoI0w/exec',
    webAppUrl: 'https://dannyschmidgall.com/streamwise.html',
    tvBridgeUrl: 'http://127.0.0.1:8787',
    tmdbKey: '24a3f0ee35ab64ef6a4e17d19b46c99c',
    region: 'US',
    autoHighlightPeek: true,
    autoActorAges: true,
    autoPodcastBadges: true,
    autoStreamingPill: true,
  };

  const DEFAULT_SERVICES = [
    { id: 'netflix', name: 'Netflix', monthlyPrice: 17.99, active: true, color: '#ef4444', tmdbIds: [8, 1796], domains: ['netflix.com'], searchUrl: 'https://www.netflix.com/search?q=' },
    { id: 'max', name: 'Max', monthlyPrice: 16.99, active: true, color: '#3b82f6', tmdbIds: [1899, 384, 1825], domains: ['max.com', 'play.max.com'], searchUrl: 'https://play.max.com/search?q=' },
    { id: 'hulu', name: 'Hulu', monthlyPrice: 9.99, active: true, color: '#22c55e', tmdbIds: [15], domains: ['hulu.com'], searchUrl: 'https://www.hulu.com/search?q=' },
    { id: 'prime', name: 'Prime Video', monthlyPrice: 8.99, active: true, color: '#06b6d4', tmdbIds: [9, 119], domains: ['primevideo.com', 'amazon.com'], searchUrl: 'https://www.amazon.com/s?i=instant-video&k=' },
    { id: 'tubi', name: 'Tubi (Free)', monthlyPrice: 0, active: true, free: true, color: '#f97316', tmdbIds: [73], domains: ['tubitv.com'], searchUrl: 'https://tubitv.com/search/' },
    { id: 'criterion', name: 'Criterion Channel', monthlyPrice: 10.99, active: false, color: '#f59e0b', tmdbIds: [258], domains: ['criterionchannel.com'], searchUrl: 'https://www.criterionchannel.com/search?q=' },
    { id: 'apple', name: 'Apple TV+', monthlyPrice: 9.99, active: false, color: '#cbd5e1', tmdbIds: [350], domains: ['tv.apple.com'], searchUrl: 'https://tv.apple.com/search?term=' },
    { id: 'peacock', name: 'Peacock', monthlyPrice: 7.99, active: false, color: '#eab308', tmdbIds: [386, 387], domains: ['peacocktv.com'], searchUrl: 'https://www.peacocktv.com/watch/search?q=' },
    { id: 'disney', name: 'Disney+', monthlyPrice: 13.99, active: false, color: '#6366f1', tmdbIds: [337], domains: ['disneyplus.com'], searchUrl: 'https://www.disneyplus.com/search?q=' },
    { id: 'paramount', name: 'Paramount+', monthlyPrice: 7.99, active: false, color: '#0284c7', tmdbIds: [531, 1853, 582], domains: ['paramountplus.com'], searchUrl: 'https://www.paramountplus.com/search/?q=' },
  ];

  const PODCAST_META = {
    the_rewatchables: { id: 'the_rewatchables', name: 'The Rewatchables', shortName: 'Rewatchables', icon: '🎙️' },
    the_big_picture: { id: 'the_big_picture', name: 'The Big Picture', shortName: 'Big Picture', icon: '🎬' },
    unspooled: { id: 'unspooled', name: 'Unspooled', shortName: 'Unspooled', icon: '🎞️' },
    hdtgm: { id: 'hdtgm', name: 'How Did This Get Made?', shortName: 'HDTGM', icon: '🤯' },
    what_went_wrong: { id: 'what_went_wrong', name: 'What Went Wrong', shortName: 'What Went Wrong', icon: '🔧' },
    blank_check: { id: 'blank_check', name: 'Blank Check', shortName: 'Blank Check', icon: '💸' },
  };

  // Single common English words that are also movie titles; require stronger evidence in freeform text
  const AMBIGUOUS_SINGLE_WORDS = new Set([
    'a', 'after', 'air', 'ali', 'alien', 'all', 'alone', 'am', 'an', 'and', 'anna', 'army', 'art',
    'away', 'baby', 'back', 'bad', 'base', 'beast', 'best', 'big', 'bird', 'black', 'blind', 'blood',
    'blue', 'body', 'bolt', 'book', 'born', 'boss', 'bound', 'boy', 'boys', 'brave', 'break', 'brick',
    'bridge', 'burn', 'call', 'camp', 'candy', 'cap', 'car', 'cars', 'cast', 'cat', 'cats', 'cell',
    'change', 'chase', 'chef', 'child', 'city', 'clean', 'clear', 'click', 'close', 'clown', 'clue',
    'cold', 'color', 'come', 'cool', 'copy', 'core', 'crash', 'crawl', 'crew', 'crime', 'cross',
    'cube', 'cure', 'cut', 'dad', 'dance', 'dark', 'date', 'dawn', 'day', 'days', 'dead', 'deal',
    'dear', 'death', 'deep', 'devil', 'die', 'dirty', 'dog', 'dogs', 'done', 'door', 'down', 'drag',
    'dream', 'drift', 'drive', 'drop', 'dunk', 'dusk', 'dust', 'earth', 'east', 'easy', 'edge',
    'eight', 'elf', 'emma', 'empty', 'end', 'enemy', 'epic', 'escape', 'eve', 'even', 'ever', 'evil',
    'exit', 'eye', 'eyes', 'face', 'fact', 'fade', 'fair', 'faith', 'fake', 'fall', 'fame', 'family',
    'far', 'fast', 'fat', 'fate', 'fear', 'feast', 'feel', 'fell', 'fever', 'few', 'field', 'fight',
    'film', 'final', 'find', 'fine', 'fire', 'first', 'fish', 'fit', 'five', 'fix', 'flash', 'flat',
    'flesh', 'flight', 'flip', 'float', 'flood', 'floor', 'flow', 'fly', 'focus', 'fog', 'fold',
    'food', 'fool', 'foot', 'force', 'form', 'fort', 'found', 'four', 'fox', 'frame', 'frank', 'freak',
    'free', 'fresh', 'friend', 'fright', 'frog', 'from', 'front', 'frost', 'frozen', 'full', 'fun',
    'funny', 'fury', 'future', 'game', 'games', 'gang', 'gap', 'gate', 'get', 'ghost', 'giant',
    'gift', 'girl', 'girls', 'give', 'glass', 'glow', 'go', 'goat', 'god', 'gold', 'gone', 'good',
    'grace', 'grade', 'grand', 'grave', 'gray', 'great', 'greed', 'green', 'grey', 'grid', 'grief',
    'grim', 'grind', 'grip', 'grow', 'guard', 'guest', 'guide', 'guilt', 'gun', 'guns', 'guy', 'guys',
    'hair', 'half', 'hall', 'hand', 'hands', 'hang', 'happy', 'hard', 'harm', 'hate', 'haunt', 'have',
    'head', 'heal', 'hear', 'heart', 'heat', 'heavy', 'hell', 'hello', 'help', 'her', 'here', 'hero',
    'hers', 'hey', 'hide', 'high', 'hill', 'him', 'hint', 'his', 'hit', 'hold', 'hole', 'home',
    'honest', 'honey', 'honor', 'hood', 'hook', 'hope', 'horn', 'horror', 'horse', 'host', 'hot',
    'hotel', 'hour', 'hours', 'house', 'how', 'huge', 'human', 'hunt', 'hurt', 'hush', 'ice', 'idea',
    'idle', 'if', 'ill', 'in', 'inner', 'inside', 'into', 'iron', 'is', 'island', 'it', 'its', 'jack',
    'jade', 'jail', 'jam', 'jane', 'jaws', 'jazz', 'jeep', 'jerk', 'jet', 'job', 'jobs', 'joe',
    'john', 'join', 'joke', 'joker', 'joy', 'judge', 'juice', 'jump', 'june', 'jung', 'junk', 'jury',
    'just', 'keep', 'key', 'keys', 'kick', 'kid', 'kids', 'kill', 'kind', 'king', 'kings', 'kiss',
    'knife', 'knock', 'know', 'known', 'lady', 'lake', 'lamb', 'land', 'lane', 'large', 'last',
    'late', 'later', 'laugh', 'law', 'laws', 'lay', 'lazy', 'lead', 'leaf', 'lean', 'leap', 'learn',
    'least', 'leave', 'left', 'leg', 'less', 'let', 'level', 'liar', 'lie', 'lies', 'life', 'lift',
    'light', 'like', 'limit', 'line', 'lines', 'link', 'lion', 'lip', 'list', 'lit', 'little', 'live',
    'lives', 'load', 'loan', 'local', 'lock', 'log', 'lone', 'long', 'look', 'loop', 'loose', 'lord',
    'lose', 'loss', 'lost', 'lot', 'lots', 'loud', 'love', 'loved', 'lover', 'low', 'lower', 'loyal',
    'luck', 'lucky', 'lump', 'lunch', 'lust', 'mad', 'made', 'magic', 'maid', 'mail', 'main', 'major',
    'make', 'maker', 'male', 'mall', 'mama', 'man', 'many', 'map', 'march', 'mark', 'mars', 'mask',
    'mass', 'match', 'mate', 'max', 'may', 'maybe', 'mayor', 'maze', 'me', 'meal', 'mean', 'meat',
    'media', 'meet', 'melt', 'men', 'mercy', 'mere', 'merge', 'merry', 'mess', 'metal', 'metro',
    'mice', 'mid', 'might', 'mild', 'mile', 'miles', 'milk', 'mill', 'mind', 'mine', 'minor', 'mint',
    'minus', 'miss', 'mist', 'mix', 'mixed', 'mob', 'mode', 'model', 'mom', 'money', 'month', 'mood',
    'moon', 'moral', 'more', 'most', 'mother', 'motor', 'mount', 'mouse', 'mouth', 'move', 'movie',
    'much', 'mud', 'music', 'must', 'mute', 'my', 'myth', 'nail', 'naked', 'name', 'names', 'nanny',
    'nap', 'narrow', 'nasty', 'near', 'neat', 'neck', 'need', 'needs', 'nerve', 'nest', 'net', 'never',
    'new', 'news', 'next', 'nice', 'nick', 'night', 'nine', 'no', 'noble', 'nod', 'noise', 'none',
    'noon', 'nope', 'nor', 'norm', 'north', 'nose', 'not', 'note', 'notes', 'novel', 'now', 'nude',
    'numb', 'nurse', 'nut', 'nuts', 'oath', 'odd', 'odds', 'of', 'off', 'offer', 'often', 'oil', 'ok',
    'okay', 'old', 'older', 'olive', 'omega', 'omen', 'on', 'once', 'one', 'ones', 'only', 'onto',
    'open', 'opera', 'or', 'oral', 'orbit', 'order', 'other', 'ought', 'our', 'ours', 'out', 'outer',
    'over', 'owe', 'own', 'owner', 'pace', 'pack', 'pad', 'page', 'pages', 'paid', 'pain', 'paint',
    'pair', 'pale', 'palm', 'pan', 'panel', 'panic', 'paper', 'par', 'park', 'part', 'parts', 'party',
    'pass', 'past', 'paste', 'pat', 'patch', 'path', 'paul', 'pause', 'pay', 'peace', 'peak', 'pearl',
    'peer', 'pen', 'penny', 'per', 'perk', 'pet', 'peter', 'phase', 'phone', 'photo', 'piano', 'pick',
    'picks', 'piece', 'pig', 'pile', 'pill', 'pilot', 'pin', 'pinch', 'pine', 'pink', 'pipe', 'pit',
    'pitch', 'pity', 'place', 'plain', 'plan', 'plane', 'plant', 'plate', 'play', 'plays', 'plea',
    'plot', 'plow', 'plug', 'plus', 'poem', 'poet', 'point', 'poke', 'polar', 'pole', 'poll', 'pond',
    'pool', 'poor', 'pop', 'porch', 'pork', 'port', 'pose', 'post', 'pot', 'pound', 'pour', 'power',
    'pray', 'press', 'prey', 'price', 'pride', 'prime', 'print', 'prior', 'prize', 'pro', 'probe',
    'prom', 'proof', 'prop', 'proud', 'prove', 'proxy', 'pub', 'pull', 'pulse', 'pump', 'punch',
    'punk', 'pupil', 'puppy', 'pure', 'purge', 'push', 'put', 'queen', 'queer', 'quest', 'quick',
    'quiet', 'quilt', 'quit', 'quite', 'quiz', 'quote', 'race', 'rack', 'radar', 'radio', 'rage',
    'raid', 'rail', 'rain', 'raise', 'rake', 'rally', 'ram', 'ran', 'ranch', 'range', 'rank', 'rapid',
    'rare', 'rash', 'rat', 'rate', 'rates', 'ratio', 'raw', 'ray', 'rays', 'reach', 'react', 'read',
    'reads', 'ready', 'real', 'realm', 'rear', 'rebel', 'red', 'reed', 'reef', 'reel', 'refer',
    'reign', 'relax', 'relay', 'relic', 'rent', 'repay', 'reply', 'reset', 'rest', 'retro', 'rev',
    'rib', 'rice', 'rich', 'rick', 'rid', 'ride', 'rider', 'ridge', 'rifle', 'right', 'rigid', 'rim',
    'ring', 'rings', 'rinse', 'riot', 'rip', 'rise', 'risen', 'risk', 'risks', 'risky', 'rite',
    'rival', 'river', 'road', 'roads', 'roam', 'roar', 'roast', 'rob', 'robe', 'robin', 'robot',
    'rock', 'rocks', 'rocky', 'rod', 'rode', 'rogue', 'role', 'roles', 'roll', 'rolls', 'roman',
    'rome', 'roof', 'room', 'rooms', 'root', 'roots', 'rope', 'rose', 'roses', 'rot', 'rough', 'round',
    'route', 'row', 'rows', 'royal', 'rub', 'ruby', 'rude', 'rug', 'ruin', 'ruins', 'rule', 'rules',
    'rum', 'rumor', 'run', 'runs', 'rural', 'rush', 'rust', 'rusty', 'ruth', 'sack', 'sad', 'safe',
    'saga', 'sage', 'said', 'sail', 'saint', 'sake', 'salad', 'sale', 'sales', 'sally', 'salon',
    'salt', 'salty', 'sam', 'same', 'sand', 'sandy', 'sane', 'sang', 'sank', 'santa', 'sap', 'sat',
    'satin', 'sauce', 'save', 'saved', 'saves', 'saw', 'say', 'says', 'scale', 'scam', 'scan', 'scar',
    'scare', 'scarf', 'scary', 'scene', 'scent', 'scope', 'score', 'scorn', 'scout', 'scrap', 'scream',
    'screw', 'scrub', 'sea', 'seal', 'seam', 'seat', 'seats', 'second', 'secret', 'see', 'seed',
    'seeds', 'seek', 'seem', 'seems', 'seen', 'seize', 'self', 'sell', 'sells', 'send', 'sends',
    'sense', 'sent', 'serve', 'set', 'sets', 'seven', 'sever', 'sew', 'sex', 'sexy', 'shade', 'shady',
    'shaft', 'shake', 'shaky', 'shall', 'shame', 'shape', 'share', 'shark', 'sharp', 'shave', 'she',
    'shed', 'sheen', 'sheep', 'sheer', 'sheet', 'shelf', 'shell', 'shift', 'shine', 'shiny', 'ship',
    'ships', 'shirt', 'shock', 'shoe', 'shoes', 'shone', 'shook', 'shoot', 'shop', 'shops', 'shore',
    'short', 'shot', 'shots', 'shout', 'shove', 'show', 'shown', 'shows', 'shred', 'shrew', 'shrub',
    'shrug', 'shut', 'shy', 'sick', 'side', 'sides', 'siege', 'sigh', 'sight', 'sign', 'signs',
    'silk', 'silky', 'silly', 'silver', 'since', 'sing', 'sings', 'sink', 'sinks', 'sin', 'sins',
    'sip', 'sir', 'sire', 'siren', 'sit', 'site', 'sites', 'sits', 'six', 'sixth', 'sixty', 'size',
    'sized', 'sizes', 'skate', 'ski', 'skid', 'skill', 'skim', 'skin', 'skip', 'skirt', 'skull',
    'sky', 'slab', 'slack', 'slain', 'slam', 'slang', 'slant', 'slap', 'slash', 'slate', 'slave',
    'slay', 'sled', 'sleek', 'sleep', 'sleet', 'slept', 'slice', 'slick', 'slid', 'slide', 'slim',
    'slime', 'sling', 'slink', 'slip', 'slips', 'slit', 'slob', 'slope', 'slot', 'slow', 'slug',
    'slum', 'slump', 'slur', 'smack', 'small', 'smart', 'smash', 'smear', 'smell', 'smelt', 'smile',
    'smirk', 'smite', 'smith', 'smock', 'smog', 'smoke', 'smoky', 'snack', 'snag', 'snail', 'snake',
    'snap', 'snare', 'snarl', 'sneak', 'sneer', 'snide', 'sniff', 'snipe', 'snob', 'snoop', 'snore',
    'snort', 'snout', 'snow', 'snowy', 'snub', 'snuck', 'snuff', 'snug', 'so', 'soak', 'soap', 'soapy',
    'soar', 'sob', 'sober', 'sock', 'socks', 'soda', 'sofa', 'soft', 'soggy', 'soil', 'solar', 'sold',
    'sole', 'solid', 'solo', 'solve', 'some', 'son', 'sonar', 'song', 'songs', 'sonic', 'sons',
    'soon', 'soot', 'soothe', 'sore', 'sorry', 'sort', 'sorts', 'soul', 'souls', 'sound', 'soup',
    'sour', 'south', 'sow', 'space', 'spade', 'span', 'spank', 'spar', 'spare', 'spark', 'spasm',
    'spat', 'spawn', 'speak', 'spear', 'spec', 'speck', 'sped', 'speed', 'spell', 'spend', 'spent',
    'sperm', 'spice', 'spicy', 'spied', 'spiel', 'spies', 'spike', 'spiky', 'spill', 'spilt', 'spin',
    'spine', 'spiny', 'spire', 'spit', 'spite', 'splat', 'split', 'spoil', 'spoke', 'spoof', 'spook',
    'spool', 'spoon', 'spore', 'sport', 'spot', 'spots', 'spout', 'spray', 'spree', 'sprig', 'spud',
    'spun', 'spunk', 'spur', 'spurn', 'spurt', 'spy', 'squad', 'squat', 'squaw', 'squib', 'squid',
    'stab', 'stack', 'staff', 'stag', 'stage', 'stagy', 'stain', 'stair', 'stake', 'stale', 'stalk',
    'stall', 'stamp', 'stand', 'stank', 'staph', 'star', 'stare', 'stark', 'stars', 'start', 'stash',
    'state', 'stats', 'stave', 'stay', 'stays', 'stead', 'steak', 'steal', 'steam', 'steed', 'steel',
    'steep', 'steer', 'stem', 'step', 'steps', 'stern', 'stew', 'stick', 'stiff', 'still', 'stilt',
    'sting', 'stink', 'stint', 'stir', 'stock', 'stoic', 'stoke', 'stole', 'stomp', 'stone', 'stony',
    'stood', 'stool', 'stoop', 'stop', 'stops', 'store', 'stork', 'storm', 'story', 'stout', 'stove',
    'stow', 'strap', 'straw', 'stray', 'strep', 'strew', 'strip', 'strop', 'strum', 'strut', 'stub',
    'stuck', 'stud', 'study', 'stuff', 'stump', 'stun', 'stung', 'stunk', 'stunt', 'style', 'suave',
    'sub', 'such', 'suck', 'sucks', 'suds', 'sue', 'suede', 'sugar', 'suit', 'suite', 'suits', 'sulk',
    'sulky', 'sully', 'sum', 'sumac', 'sums', 'sun', 'sung', 'sunk', 'sunny', 'super', 'surer',
    'surf', 'surge', 'surly', 'sushi', 'swab', 'swag', 'swain', 'swam', 'swami', 'swamp', 'swan',
    'swank', 'swap', 'swarm', 'swash', 'swat', 'swath', 'sway', 'swear', 'sweat', 'sweep', 'sweet',
    'swell', 'swept', 'swift', 'swig', 'swill', 'swim', 'swine', 'swing', 'swipe', 'swirl', 'swish',
    'swiss', 'swoon', 'swoop', 'sword', 'swore', 'sworn', 'swum', 'swung', 'synch', 'syrup', 'tab',
    'tabby', 'table', 'taboo', 'tacit', 'tack', 'tacky', 'taco', 'tact', 'tag', 'tags', 'tail',
    'tails', 'taint', 'take', 'taken', 'takes', 'tale', 'tales', 'talk', 'talks', 'tall', 'tally',
    'talon', 'tame', 'tamer', 'tamp', 'tan', 'tang', 'tango', 'tangy', 'tank', 'tanks', 'tap', 'tape',
    'taper', 'tapes', 'taps', 'tar', 'tardy', 'tarot', 'tarp', 'tarry', 'tart', 'task', 'tasks',
    'taste', 'tasty', 'tat', 'tatty', 'taunt', 'taut', 'tawny', 'tax', 'taxes', 'taxi', 'tea',
    'teach', 'teak', 'teal', 'team', 'teams', 'tear', 'tears', 'tease', 'teat', 'tech', 'ted',
    'teddy', 'tee', 'teem', 'teen', 'teens', 'teeth', 'tell', 'tells', 'temp', 'tempo', 'tempt',
    'ten', 'tend', 'tends', 'tenet', 'tenor', 'tense', 'tent', 'tenth', 'tents', 'tepee', 'tepid',
    'term', 'terms', 'tern', 'terry', 'terse', 'test', 'tests', 'testy', 'tetra', 'text', 'texts',
    'than', 'thank', 'that', 'thaw', 'the', 'theft', 'their', 'them', 'theme', 'then', 'there',
    'these', 'theta', 'they', 'thick', 'thief', 'thigh', 'thin', 'thing', 'think', 'third', 'this',
    'thong', 'thorn', 'those', 'thou', 'three', 'threw', 'throb', 'throe', 'throw', 'thrum', 'thud',
    'thug', 'thumb', 'thump', 'thus', 'thyme', 'tiara', 'tibia', 'tic', 'tick', 'ticks', 'tidal',
    'tide', 'tides', 'tidy', 'tie', 'tied', 'tier', 'tiers', 'ties', 'tiff', 'tiger', 'tight',
    'tilde', 'tile', 'tiled', 'tiles', 'till', 'tilt', 'tim', 'time', 'timed', 'timer', 'times',
    'timid', 'tin', 'tine', 'tinge', 'tinny', 'tint', 'tiny', 'tip', 'tippy', 'tips', 'tipsy', 'tire',
    'tired', 'tires', 'titan', 'tithe', 'title', 'to', 'toad', 'toast', 'today', 'toddy', 'toe',
    'toes', 'tofu', 'toga', 'toil', 'token', 'told', 'toll', 'tolls', 'tom', 'tomb', 'tombs', 'tome',
    'ton', 'tonal', 'tone', 'toned', 'toner', 'tones', 'tongs', 'tonic', 'tons', 'tony', 'too',
    'took', 'tool', 'tools', 'toot', 'tooth', 'top', 'topaz', 'topic', 'tops', 'toque', 'torah',
    'torch', 'tore', 'torn', 'torso', 'tort', 'torte', 'tory', 'toss', 'tot', 'total', 'tote',
    'totem', 'touch', 'tough', 'tour', 'tours', 'tout', 'tow', 'towel', 'tower', 'town', 'towns',
    'toxic', 'toxin', 'toy', 'toys', 'trace', 'track', 'tract', 'trade', 'trail', 'train', 'trait',
    'tram', 'tramp', 'trap', 'traps', 'trash', 'trawl', 'tray', 'trays', 'tread', 'treat', 'tree',
    'trees', 'trek', 'trend', 'tress', 'triad', 'trial', 'tribe', 'trice', 'trick', 'tried', 'trier',
    'tries', 'trig', 'trill', 'trim', 'trio', 'trip', 'tripe', 'trips', 'trite', 'trod', 'troll',
    'tromp', 'troop', 'trope', 'trot', 'troth', 'trots', 'trout', 'trove', 'trow', 'troy', 'truce',
    'truck', 'trudge', 'true', 'truer', 'truly', 'trump', 'trunk', 'truss', 'trust', 'truth', 'try',
    'tryst', 'tub', 'tuba', 'tubal', 'tubby', 'tube', 'tuber', 'tubes', 'tubs', 'tuck', 'tuft',
    'tug', 'tugs', 'tulip', 'tulle', 'tum', 'tumor', 'tuna', 'tune', 'tuned', 'tuner', 'tunes',
    'tunic', 'turbo', 'turd', 'turf', 'turk', 'turn', 'turns', 'tush', 'tusk', 'tusks', 'tut',
    'tutor', 'tutu', 'tux', 'twain', 'twang', 'tweak', 'tweed', 'tweet', 'twerp', 'twice', 'twig',
    'twigs', 'twill', 'twin', 'twine', 'twins', 'twirl', 'twist', 'twit', 'twixt', 'two', 'twos',
    'tying', 'tyke', 'type', 'typed', 'types', 'typo', 'tyro', 'tzar', 'udder', 'ugh', 'ugly',
    'ulcer', 'ultra', 'um', 'umber', 'umbra', 'ump', 'un', 'unapt', 'unarm', 'unbar', 'unbid',
    'unbox', 'uncap', 'uncle', 'uncut', 'under', 'undid', 'undo', 'undue', 'unfed', 'unfit', 'unfix',
    'unify', 'union', 'unit', 'unite', 'units', 'unity', 'unlit', 'unman', 'unmet', 'unpeg', 'unpen',
    'unpin', 'unrig', 'unsay', 'unset', 'unsew', 'untie', 'until', 'unwed', 'unzip', 'up', 'upend',
    'upped', 'upper', 'ups', 'upset', 'urban', 'urchin', 'urge', 'urged', 'urges', 'urine', 'urn',
    'urns', 'us', 'usage', 'use', 'used', 'user', 'users', 'uses', 'usher', 'using', 'usual', 'usurp',
    'usury', 'uteri', 'utter', 'uvula', 'vac', 'vague', 'vain', 'vale', 'valet', 'valid', 'valor',
    'value', 'valve', 'vamp', 'van', 'vane', 'vans', 'vapor', 'vary', 'vase', 'vases', 'vast', 'vat',
    'vats', 'vault', 'vaunt', 'veal', 'veer', 'veers', 'veg', 'vegan', 'veil', 'veils', 'vein',
    'veins', 'velar', 'veldt', 'velum', 'venal', 'vend', 'vends', 'venin', 'venom', 'vent', 'vents',
    'venue', 'venus', 'verb', 'verbs', 'verge', 'versa', 'verse', 'verso', 'verst', 'verve', 'very',
    'vest', 'vests', 'vet', 'vetch', 'veto', 'vets', 'vex', 'vexed', 'vexes', 'via', 'vial', 'vials',
    'viand', 'vibe', 'vibes', 'vicar', 'vice', 'vices', 'video', 'vie', 'vied', 'vies', 'view',
    'views', 'vigil', 'vigor', 'vile', 'viler', 'villa', 'vim', 'vine', 'vines', 'vino', 'vinyl',
    'viola', 'viper', 'viral', 'vireo', 'virus', 'visa', 'visas', 'vise', 'vises', 'visit', 'visor',
    'vista', 'vita', 'vitae', 'vital', 'viva', 'vivid', 'vixen', 'viz', 'vizor', 'vocal', 'vodka',
    'vogue', 'voice', 'void', 'voids', 'voila', 'voile', 'vole', 'voles', 'volt', 'volts', 'vomit',
    'vote', 'voted', 'voter', 'votes', 'vouch', 'vow', 'vowed', 'vowel', 'vows', 'vulva', 'vying',
    'wack', 'wacky', 'wad', 'wade', 'waded', 'wader', 'wades', 'wadi', 'wads', 'wafer', 'waft',
    'wafts', 'wag', 'wage', 'waged', 'wager', 'wages', 'wagon', 'wags', 'waif', 'waifs', 'wail',
    'wails', 'wain', 'waist', 'wait', 'waits', 'waive', 'wake', 'waked', 'waken', 'wakes', 'wale',
    'wales', 'walk', 'walks', 'wall', 'walls', 'wally', 'waltz', 'wan', 'wand', 'wands', 'wane',
    'waned', 'wanes', 'wank', 'want', 'wants', 'war', 'ward', 'wards', 'ware', 'wares', 'warm',
    'warms', 'warn', 'warns', 'warp', 'warps', 'wars', 'wart', 'warts', 'warty', 'wary', 'was',
    'wash', 'washy', 'wasp', 'wasps', 'waste', 'watch', 'water', 'watt', 'watts', 'wave', 'waved',
    'waver', 'waves', 'wavy', 'wax', 'waxed', 'waxen', 'waxes', 'waxy', 'way', 'ways', 'we', 'weak',
    'weal', 'wean', 'weans', 'wear', 'wears', 'weary', 'weave', 'web', 'webs', 'wed', 'wedge',
    'weds', 'wee', 'weed', 'weeds', 'weedy', 'week', 'weeks', 'ween', 'weep', 'weeps', 'weepy',
    'weft', 'weigh', 'weird', 'weir', 'weirs', 'weld', 'welds', 'well', 'wells', 'welsh', 'welt',
    'welts', 'wen', 'wench', 'wend', 'wends', 'went', 'wept', 'were', 'west', 'wet', 'wets', 'whack',
    'whale', 'wham', 'wharf', 'what', 'wheat', 'wheel', 'whelk', 'whelm', 'whelp', 'when', 'where',
    'whet', 'whets', 'whew', 'whey', 'which', 'whiff', 'while', 'whim', 'whims', 'whine', 'whiny',
    'whip', 'whips', 'whir', 'whirl', 'whirr', 'whirs', 'whisk', 'whist', 'whit', 'white', 'whits',
    'whiz', 'whizz', 'who', 'whoa', 'whole', 'whom', 'whoop', 'whop', 'whore', 'whorl', 'whose',
    'whoso', 'why', 'wick', 'wicks', 'wide', 'widen', 'wider', 'widow', 'width', 'wield', 'wife',
    'wig', 'wight', 'wigs', 'wild', 'wilds', 'wile', 'wiled', 'wiles', 'will', 'wills', 'willy',
    'wilt', 'wilts', 'wily', 'wimp', 'wimps', 'wimpy', 'win', 'wince', 'winch', 'wind', 'winds',
    'windy', 'wine', 'wined', 'wines', 'wing', 'wings', 'wink', 'winks', 'wino', 'winos', 'wins',
    'winze', 'wipe', 'wiped', 'wiper', 'wipes', 'wire', 'wired', 'wirer', 'wires', 'wiry', 'wise',
    'wised', 'wiser', 'wises', 'wish', 'wisp', 'wisps', 'wispy', 'wist', 'wit', 'witch', 'wite',
    'with', 'withe', 'withy', 'wits', 'witty', 'wive', 'wived', 'wives', 'wiz', 'woad', 'wodge',
    'woe', 'woes', 'wok', 'woke', 'woken', 'woks', 'wold', 'wolds', 'wolf', 'wolfs', 'woman',
    'womb', 'wombs', 'women', 'won', 'wonk', 'wonks', 'wonky', 'wont', 'woo', 'wood', 'woods',
    'woody', 'wooed', 'wooer', 'woof', 'woofs', 'wool', 'wools', 'wooly', 'woos', 'woozy', 'word',
    'words', 'wordy', 'wore', 'work', 'works', 'world', 'worm', 'worms', 'wormy', 'worn', 'worry',
    'worse', 'worst', 'worth', 'wort', 'worts', 'would', 'wound', 'wove', 'woven', 'wow', 'wowed',
    'wows', 'wrack', 'wrap', 'wraps', 'wrath', 'wreak', 'wreck', 'wren', 'wrens', 'wrest', 'wrier',
    'wring', 'wrist', 'writ', 'write', 'writs', 'wrong', 'wrote', 'wroth', 'wrung', 'wry', 'wryer',
    'wryly', 'wuss', 'wussy', 'xenon', 'xerox', 'xylem', 'yacht', 'yack', 'yacks', 'yahoo', 'yak',
    'yaks', 'yam', 'yams', 'yang', 'yank', 'yanks', 'yap', 'yaps', 'yard', 'yards', 'yare', 'yarn',
    'yarns', 'yaw', 'yawed', 'yawl', 'yawls', 'yawn', 'yawns', 'yawp', 'yawps', 'yaws', 'yay', 'yea',
    'yeah', 'year', 'yearn', 'years', 'yeas', 'yeast', 'yegg', 'yeggs', 'yell', 'yells', 'yelp',
    'yelps', 'yen', 'yens', 'yep', 'yerba', 'yes', 'yeses', 'yet', 'yeti', 'yetis', 'yew', 'yews',
    'yield', 'yikes', 'yin', 'yip', 'yipe', 'yipes', 'yips', 'yob', 'yobs', 'yock', 'yocks', 'yodel',
    'yodh', 'yodhs', 'yods', 'yoga', 'yogas', 'yogi', 'yogic', 'yogin', 'yogis', 'yoke', 'yoked',
    'yokel', 'yokes', 'yolk', 'yolks', 'yolky', 'yom', 'yon', 'yond', 'yoni', 'yore', 'you', 'young',
    'your', 'yours', 'youth', 'yow', 'yowe', 'yowl', 'yowls', 'yows', 'yuan', 'yuans', 'yuca',
    'yucca', 'yuck', 'yucks', 'yucky', 'yuga', 'yugas', 'yuk', 'yukky', 'yuks', 'yule', 'yules',
    'yummy', 'yump', 'yups', 'yurt', 'yurts', 'ywis', 'zany', 'zap', 'zaps', 'zarf', 'zeal', 'zeals',
    'zebra', 'zebu', 'zebus', 'zed', 'zeds', 'zee', 'zees', 'zero', 'zeros', 'zest', 'zests',
    'zesty', 'zeta', 'zetas', 'zilch', 'zinc', 'zincs', 'zine', 'zines', 'zing', 'zings', 'zingy',
    'zip', 'zippy', 'zips', 'ziti', 'zitis', 'ziz', 'zloty', 'zoa', 'zoeae', 'zoeal', 'zoeas',
    'zoic', 'zombi', 'zona', 'zonal', 'zone', 'zoned', 'zoner', 'zones', 'zonk', 'zonks', 'zoo',
    'zook', 'zooks', 'zoom', 'zooms', 'zoon', 'zoons', 'zoos', 'zori', 'zoril', 'zoris', 'zouave',
    'zouk', 'zouks', 'zyme', 'zymes',
  ]);

  function normalizeTitle(raw) {
    if (!raw) return '';
    return String(raw)
      .normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .toLowerCase()
      .replace(/&/g, ' and ')
      .replace(/['’`]/g, '')
      .replace(/[^a-z0-9]+/g, ' ')
      .trim()
      .replace(/\s+/g, ' ');
  }

  function stripLeadingArticle(norm) {
    return String(norm || '').replace(/^(the|a|an)\s+/, '');
  }

  function escapeRegex(s) {
    return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  }

  /**
   * Clean raw movie titles extracted from web pages (strip trailing year, " - IMDb", etc.)
   */
  function parseTitleAndYear(raw) {
    if (!raw) return { title: '', year: null };
    let text = String(raw).trim();
    text = text
      .replace(/\s*[-–—|•]\s*(IMDb|Letterboxd|Wikipedia|Rotten Tomatoes|The Movie Database|TMDB|YouTube).*$/i, '')
      .replace(/\s*\((?:film|movie|\d{4}\s+film|\d{4}\s+movie)\)\s*$/i, function (m) {
        const ym = m.match(/(19\d{2}|20\d{2})/);
        return ym ? ` (${ym[1]})` : '';
      })
      .trim();

    let year = null;
    const yearMatch = text.match(/[\(\[]\s*((?:19|20)\d{2})\s*[\)\]]\s*$/);
    if (yearMatch) {
      year = parseInt(yearMatch[1], 10);
      text = text.slice(0, yearMatch.index).trim();
    }
    return { title: text, year };
  }

  /**
   * Build an ultra-fast in-memory Personal Film Graph from seed + podcast catalog + local state.
   */
  function buildFilmIndex(seed, podcastTitles, localState) {
    const safeSeed = seed || {};
    const safePods = podcastTitles || {};
    const safeLocal = localState || {};

    const watchedByNorm = new Map();
    const watchedByTmdb = new Map();
    const watchlistByNorm = new Map();
    const watchlistByTmdb = new Map();
    const playlistsByNorm = new Map();
    const podcastsByNorm = new Map();
    const catalogByNorm = new Map();
    const playlistsList = [];

    function upsertCatalog(entry) {
      const norm = normalizeTitle(entry.title);
      if (!norm) return null;
      const existing = catalogByNorm.get(norm);
      if (!existing) {
        catalogByNorm.set(norm, {
          title: entry.title,
          norm,
          year: entry.year || null,
          tmdbId: entry.tmdbId || null,
          posterUrl: entry.posterUrl || null,
          letterboxdUri: entry.letterboxdUri || null,
          services: Array.isArray(entry.services) ? [...entry.services] : [],
        });
      } else {
        if (!existing.year && entry.year) existing.year = entry.year;
        if (!existing.tmdbId && entry.tmdbId) existing.tmdbId = entry.tmdbId;
        if (!existing.posterUrl && entry.posterUrl) existing.posterUrl = entry.posterUrl;
        if (!existing.letterboxdUri && entry.letterboxdUri) existing.letterboxdUri = entry.letterboxdUri;
        if (Array.isArray(entry.services) && entry.services.length) {
          existing.services = Array.from(new Set([...existing.services, ...entry.services]));
        }
      }
      return norm;
    }

    // 1. Watched vault (seed + local additions)
    const allWatched = [
      ...(Array.isArray(safeSeed.watched) ? safeSeed.watched : []),
      ...(Array.isArray(safeLocal.watchedAdded) ? safeLocal.watchedAdded : []),
    ];
    for (const w of allWatched) {
      const title = w.title || w.name;
      const norm = upsertCatalog({
        title,
        year: w.year ? Number(w.year) : null,
        tmdbId: w.tmdbId ? Number(w.tmdbId) : null,
        posterUrl: w.posterUrl || null,
        letterboxdUri: w.letterboxdUri || null,
      });
      if (!norm) continue;
      const rec = {
        title,
        year: w.year ? Number(w.year) : null,
        watchedDate: w.watchedDate || w.date || null,
        rating: w.rating != null && w.rating !== '' ? Number(w.rating) : null,
        rewatch: Boolean(w.rewatch),
        letterboxdUri: w.letterboxdUri || null,
        tmdbId: w.tmdbId ? Number(w.tmdbId) : null,
        posterUrl: w.posterUrl || null,
        notes: w.notes || '',
        provider: w.provider || '',
      };
      watchedByNorm.set(norm, rec);
      if (rec.tmdbId) watchedByTmdb.set(rec.tmdbId, rec);
    }

    // 2. Watchlist & Up Next (seed + local additions - removed)
    const removedNorms = new Set((safeLocal.removedWatchlist || []).map(normalizeTitle));
    const allWatchlist = [
      ...(Array.isArray(safeSeed.watchlist) ? safeSeed.watchlist : []),
      ...(Array.isArray(safeLocal.watchlistAdded) ? safeLocal.watchlistAdded : []),
    ];
    for (const wl of allWatchlist) {
      const title = wl.title || wl.name;
      const norm = normalizeTitle(title);
      if (!norm || removedNorms.has(norm)) continue;
      upsertCatalog({
        title,
        year: wl.year ? Number(wl.year) : null,
        tmdbId: wl.tmdbId ? Number(wl.tmdbId) : null,
        posterUrl: wl.posterUrl || null,
        letterboxdUri: wl.letterboxdUri || null,
        services: wl.services || [],
      });
      const prev = watchlistByNorm.get(norm);
      const isUpNext =
        Boolean(wl.priority) ||
        String(wl.status || '').toUpperCase() === 'UP_NEXT' ||
        (prev && prev.priority);
      const rec = {
        title,
        year: wl.year ? Number(wl.year) : (prev ? prev.year : null),
        addedDate: wl.addedDate || (prev ? prev.addedDate : null),
        priority: isUpNext,
        status: isUpNext ? 'UP_NEXT' : 'WATCHLIST',
        notes: wl.notes || (prev ? prev.notes : ''),
        savedQuote: wl.savedQuote || (prev ? prev.savedQuote : ''),
        savedFromUrl: wl.savedFromUrl || (prev ? prev.savedFromUrl : ''),
        savedFromTitle: wl.savedFromTitle || (prev ? prev.savedFromTitle : ''),
        tmdbId: wl.tmdbId ? Number(wl.tmdbId) : (prev ? prev.tmdbId : null),
        posterUrl: wl.posterUrl || (prev ? prev.posterUrl : null),
        letterboxdUri: wl.letterboxdUri || (prev ? prev.letterboxdUri : null),
        services: Array.isArray(wl.services) && wl.services.length ? wl.services : (prev ? prev.services : []),
      };
      watchlistByNorm.set(norm, rec);
      if (rec.tmdbId) watchlistByTmdb.set(rec.tmdbId, rec);
    }

    // 3. Subscribed Curated Playlists + User Custom Playlists
    const allPlaylists = [
      ...(Array.isArray(safeSeed.playlists) ? safeSeed.playlists : []),
      ...(Array.isArray(safeLocal.customPlaylists) ? safeLocal.customPlaylists : []),
    ];
    for (const pl of allPlaylists) {
      const items = Array.isArray(pl.items) ? pl.items : (Array.isArray(pl.movies) ? pl.movies : []);
      playlistsList.push({
        id: pl.id,
        title: pl.title,
        subtitle: pl.subtitle || '',
        category: pl.category || (pl.isCustom ? 'CUSTOM' : 'CURATED'),
        iconEmoji: pl.iconEmoji || '🎬',
        sourceUrl: pl.sourceUrl || '',
        isCustom: Boolean(pl.isCustom),
        itemCount: items.length,
        items,
      });

      const podIdMatch = Object.keys(PODCAST_META).find(
        (k) => k === pl.id || (pl.title && pl.title.toLowerCase().includes(PODCAST_META[k].shortName.toLowerCase()))
      );

      for (const item of items) {
        const norm = upsertCatalog({
          title: item.title,
          year: item.year ? Number(item.year) : null,
          tmdbId: item.tmdbId ? Number(item.tmdbId) : null,
          posterUrl: item.posterUrl || null,
        });
        if (!norm) continue;
        if (!playlistsByNorm.has(norm)) playlistsByNorm.set(norm, []);
        const listArr = playlistsByNorm.get(norm);
        if (!listArr.some((x) => x.id === pl.id)) {
          listArr.push({
            id: pl.id,
            title: pl.title,
            iconEmoji: pl.iconEmoji || '🎬',
            category: pl.category || 'CURATED',
            rank: item.rank || null,
            note: item.note || '',
            isCustom: Boolean(pl.isCustom),
          });
        }
        if (podIdMatch) {
          addPodcastEntry(podcastsByNorm, norm, podIdMatch);
        }
      }
    }

    // 4. Full offline Podcast Titles catalog (2,500+ episodes across 6 podcasts)
    const PODCAST_SHOW_NOISE = new Set([
      'the rewatchables', 'rewatchables', 'the big picture', 'big picture',
      'blank check', 'unspooled', 'how did this get made', 'hdtgm', 'what went wrong',
    ]);
    for (const [podKey, titles] of Object.entries(safePods)) {
      if (!Array.isArray(titles)) continue;
      for (const rawTitle of titles) {
        let norm = normalizeTitle(rawTitle);
        if (!norm || norm.length < 2 || PODCAST_SHOW_NOISE.has(norm)) continue;
        // Skip obvious non-film podcast meta episodes like "10 best movies of 2022"
        if (/^\d+\s+best\s+|movie\s+draft|mailbag|hall\s+of\s+fame|top\s+\d+\s+movies|oscar\s+predictions/i.test(norm)) {
          continue;
        }
        // Merge article-less podcast titles into canonical vault entry (e.g. "dead dont die" -> "the dead dont die")
        if (!catalogByNorm.has(norm)) {
          if (catalogByNorm.has('the ' + norm)) {
            norm = 'the ' + norm;
          } else if (catalogByNorm.has('a ' + norm)) {
            norm = 'a ' + norm;
          } else if (catalogByNorm.has(stripLeadingArticle(norm))) {
            norm = stripLeadingArticle(norm);
          } else {
            catalogByNorm.set(norm, {
              title: toDisplayTitle(rawTitle),
              norm,
              year: null,
              tmdbId: null,
              posterUrl: null,
              letterboxdUri: null,
              services: [],
            });
          }
        }
        addPodcastEntry(podcastsByNorm, norm, podKey);
      }
    }

    // Build an article-stripped alias map for high-recall exact lookups
    const aliasToNorm = new Map();
    for (const [norm] of catalogByNorm.entries()) {
      const stripped = stripLeadingArticle(norm);
      if (stripped !== norm && stripped.length >= 4 && !aliasToNorm.has(stripped)) {
        aliasToNorm.set(stripped, norm);
      }
    }

    return {
      generatedAt: safeSeed.generatedAt || null,
      username: safeSeed.username || 'scriptedmind',
      watchedByNorm,
      watchedByTmdb,
      watchlistByNorm,
      watchlistByTmdb,
      playlistsByNorm,
      podcastsByNorm,
      catalogByNorm,
      aliasToNorm,
      playlists: playlistsList,
      counts: {
        watched: watchedByNorm.size,
        watchlist: watchlistByNorm.size,
        upNext: Array.from(watchlistByNorm.values()).filter((x) => x.priority).length,
        playlists: playlistsList.length,
        podcastFilms: podcastsByNorm.size,
        totalCatalog: catalogByNorm.size,
      },
    };
  }

  function addPodcastEntry(map, norm, podKey) {
    const meta = PODCAST_META[podKey] || { id: podKey, name: podKey, shortName: podKey, icon: '🎙️' };
    if (!map.has(norm)) map.set(norm, []);
    const arr = map.get(norm);
    if (!arr.some((p) => p.id === meta.id)) {
      arr.push(meta);
    }
  }

  function toDisplayTitle(str) {
    const minor = new Set(['a', 'an', 'and', 'as', 'at', 'but', 'by', 'for', 'in', 'nor', 'of', 'on', 'or', 'per', 'the', 'to', 'vs', 'via']);
    return String(str || '')
      .split(/\s+/)
      .map((w, i) => {
        if (!w) return w;
        const low = w.toLowerCase();
        if (i > 0 && minor.has(low)) return low;
        return low.charAt(0).toUpperCase() + low.slice(1);
      })
      .join(' ');
  }

  /**
   * Look up a single movie against the Personal Film Graph.
   */
  function lookupFilm(index, query) {
    if (!index || !query) return null;
    const tmdbId = query.tmdbId ? Number(query.tmdbId) : null;
    const parsed = parseTitleAndYear(query.title || '');
    const rawNorm = normalizeTitle(parsed.title);
    const year = query.year ? Number(query.year) : parsed.year;

    let norm = rawNorm;
    let catalog = norm ? index.catalogByNorm.get(norm) : null;

    if (!catalog && norm && index.aliasToNorm.has(norm)) {
      norm = index.aliasToNorm.get(norm);
      catalog = index.catalogByNorm.get(norm);
    }
    if (!catalog && norm && index.catalogByNorm.has('the ' + norm)) {
      norm = 'the ' + norm;
      catalog = index.catalogByNorm.get(norm);
    }

    const watchedEntry =
      (tmdbId && index.watchedByTmdb.get(tmdbId)) ||
      (norm && index.watchedByNorm.get(norm)) ||
      null;

    const watchlistEntry =
      (tmdbId && index.watchlistByTmdb.get(tmdbId)) ||
      (norm && index.watchlistByNorm.get(norm)) ||
      null;

    if (!norm && watchedEntry) norm = normalizeTitle(watchedEntry.title);
    if (!norm && watchlistEntry) norm = normalizeTitle(watchlistEntry.title);

    const playlists = (norm && index.playlistsByNorm.get(norm)) || [];
    const podcasts = (norm && index.podcastsByNorm.get(norm)) || [];

    const matched = Boolean(watchedEntry || watchlistEntry || playlists.length || podcasts.length);
    let status = 'UNSEEN';
    if (watchedEntry) status = 'WATCHED';
    else if (watchlistEntry && watchlistEntry.priority) status = 'UP_NEXT';
    else if (watchlistEntry) status = 'WATCHLIST';

    return {
      matched,
      norm: norm || rawNorm,
      title: (watchedEntry && watchedEntry.title) || (watchlistEntry && watchlistEntry.title) || (catalog && catalog.title) || parsed.title || query.title || '',
      year: year || (watchedEntry && watchedEntry.year) || (watchlistEntry && watchlistEntry.year) || (catalog && catalog.year) || null,
      tmdbId: tmdbId || (watchedEntry && watchedEntry.tmdbId) || (watchlistEntry && watchlistEntry.tmdbId) || (catalog && catalog.tmdbId) || null,
      posterUrl: (watchedEntry && watchedEntry.posterUrl) || (watchlistEntry && watchlistEntry.posterUrl) || (catalog && catalog.posterUrl) || null,
      letterboxdUri: (watchedEntry && watchedEntry.letterboxdUri) || (watchlistEntry && watchlistEntry.letterboxdUri) || (catalog && catalog.letterboxdUri) || null,
      status,
      watchedEntry,
      watchlistEntry,
      playlists,
      podcasts,
      services: (watchlistEntry && watchlistEntry.services) || (catalog && catalog.services) || [],
    };
  }

  /**
   * Map TMDB US watch/providers response to Danny's Active vs. Paused subscriptions.
   */
  function classifyProviders(usWatchData, userServices) {
    const services = Array.isArray(userServices) && userServices.length ? userServices : DEFAULT_SERVICES;
    const result = {
      onActiveSubs: [],
      onPausedSubs: [],
      otherSubs: [],
      rentOrBuy: [],
      link: (usWatchData && usWatchData.link) || null,
      verdict: 'Check Streaming',
      verdictTier: 'none', // 'active' | 'paused' | 'rent' | 'none'
    };

    if (!usWatchData) return result;

    const byTmdbId = new Map();
    const byName = new Map();
    for (const s of services) {
      for (const id of s.tmdbIds || []) byTmdbId.set(Number(id), s);
      byName.set(normalizeTitle(s.name), s);
    }

    function matchUserService(provider) {
      if (!provider) return null;
      if (byTmdbId.has(Number(provider.provider_id))) {
        return byTmdbId.get(Number(provider.provider_id));
      }
      const pName = normalizeTitle(provider.provider_name);
      for (const s of services) {
        const sName = normalizeTitle(s.name.replace(/\(free\)/i, ''));
        if (pName === sName || pName.includes(sName) || (s.id === 'max' && pName.includes('hbo'))) {
          return s;
        }
      }
      return null;
    }

    const seenActive = new Set();
    const seenPaused = new Set();
    const seenOther = new Set();

    const streamable = [
      ...(Array.isArray(usWatchData.flatrate) ? usWatchData.flatrate : []),
      ...(Array.isArray(usWatchData.free) ? usWatchData.free : []),
      ...(Array.isArray(usWatchData.ads) ? usWatchData.ads : []),
    ];

    for (const p of streamable) {
      const matched = matchUserService(p);
      if (matched) {
        if (matched.active) {
          if (!seenActive.has(matched.id)) {
            seenActive.add(matched.id);
            result.onActiveSubs.push({
              id: matched.id,
              name: matched.name,
              color: matched.color,
              free: Boolean(matched.free),
              searchUrl: matched.searchUrl || null,
              logoPath: p.logo_path || null,
            });
          }
        } else if (!seenPaused.has(matched.id)) {
          seenPaused.add(matched.id);
          result.onPausedSubs.push({
            id: matched.id,
            name: matched.name,
            color: matched.color,
            monthlyPrice: matched.monthlyPrice,
            searchUrl: matched.searchUrl || null,
            logoPath: p.logo_path || null,
          });
        }
      } else if (p.provider_name && !seenOther.has(p.provider_name)) {
        seenOther.add(p.provider_name);
        result.otherSubs.push({
          id: String(p.provider_id || p.provider_name),
          name: p.provider_name,
          logoPath: p.logo_path || null,
        });
      }
    }

    const seenRent = new Set();
    for (const p of [...(usWatchData.rent || []), ...(usWatchData.buy || [])]) {
      if (p.provider_name && !seenRent.has(p.provider_name)) {
        seenRent.add(p.provider_name);
        result.rentOrBuy.push({ name: p.provider_name, logoPath: p.logo_path || null });
      }
    }

    if (result.onActiveSubs.length > 0) {
      result.verdictTier = 'active';
      const first = result.onActiveSubs[0];
      result.verdict = first.free ? `Free on ${first.name.replace(' (Free)', '')}` : `Ready on ${first.name}`;
    } else if (result.onPausedSubs.length > 0) {
      result.verdictTier = 'paused';
      result.verdict = `Paused Sub: ${result.onPausedSubs[0].name}`;
    } else if (result.otherSubs.length > 0) {
      result.verdictTier = 'other';
      result.verdict = `On ${result.otherSubs[0].name}`;
    } else if (result.rentOrBuy.length > 0) {
      result.verdictTier = 'rent';
      result.verdict = 'Rent / Buy Only';
    } else {
      result.verdictTier = 'none';
      result.verdict = 'Not Streaming (US)';
    }

    return result;
  }

  /**
   * Accurate Actor Age at Movie Release (absorbed & upgraded from apps/actor-age).
   */
  function calculateActorAgeAtRelease(birthdayStr, releaseDateStr) {
    if (!birthdayStr || !releaseDateStr) return null;
    const bMatch = String(birthdayStr).match(/^(\d{4})(?:-(\d{2})-(\d{2}))?/);
    const rMatch = String(releaseDateStr).match(/^(\d{4})(?:-(\d{2})-(\d{2}))?/);
    if (!bMatch || !rMatch) return null;

    const bY = parseInt(bMatch[1], 10);
    const rY = parseInt(rMatch[1], 10);
    if (Number.isNaN(bY) || Number.isNaN(rY)) return null;

    let age = rY - bY;
    let exact = false;
    if (bMatch[2] && bMatch[3] && rMatch[2] && rMatch[3]) {
      const bM = parseInt(bMatch[2], 10);
      const bD = parseInt(bMatch[3], 10);
      const rM = parseInt(rMatch[2], 10);
      const rD = parseInt(rMatch[3], 10);
      if (rM < bM || (rM === bM && rD < bD)) {
        age -= 1;
      }
      exact = true;
    }

    if (age < 0 || age > 120) return null;
    return { age, exact, label: `Age ${age}` };
  }

  /**
   * Summarize an actor's filmography against your personal vault (seen count + top blind spots).
   */
  function summarizeActorFilmography(index, castCredits) {
    const credits = Array.isArray(castCredits) ? castCredits : [];
    const seen = [];
    const blindSpots = [];
    const seenIds = new Set();

    for (const c of credits) {
      if (!c || !c.title) continue;
      const key = c.id || normalizeTitle(c.title);
      if (seenIds.has(key)) continue;
      seenIds.add(key);

      const year = c.release_date ? parseInt(String(c.release_date).slice(0, 4), 10) : null;
      const hit = lookupFilm(index, { title: c.title, year, tmdbId: c.id });
      const enriched = {
        title: c.title,
        year,
        tmdbId: c.id || null,
        character: c.character || '',
        voteAverage: Number(c.vote_average || 0),
        voteCount: Number(c.vote_count || 0),
        popularity: Number(c.popularity || 0),
        posterUrl: c.poster_path ? `https://image.tmdb.org/t/p/w185${c.poster_path}` : (hit && hit.posterUrl),
        status: hit ? hit.status : 'UNSEEN',
        watchedEntry: hit ? hit.watchedEntry : null,
        playlists: hit ? hit.playlists : [],
        podcasts: hit ? hit.podcasts : [],
      };

      if (enriched.status === 'WATCHED') {
        seen.push(enriched);
      } else if (enriched.voteCount >= 120 || enriched.playlists.length > 0 || enriched.podcasts.length > 0 || enriched.status !== 'UNSEEN') {
        blindSpots.push(enriched);
      }
    }

    // Score blind spots: prioritize Up Next / Watchlist / Lists / Podcasts + critical acclaim
    blindSpots.sort((a, b) => {
      const score = (x) =>
        (x.status === 'UP_NEXT' ? 50 : x.status === 'WATCHLIST' ? 35 : 0) +
        x.playlists.length * 14 +
        x.podcasts.length * 12 +
        x.voteAverage * 3 +
        Math.min(x.popularity / 5, 10);
      return score(b) - score(a);
    });

    seen.sort((a, b) => (b.voteAverage || 0) - (a.voteAverage || 0));

    return {
      seenCount: seen.length,
      totalCredits: credits.length,
      seenTop: seen.slice(0, 8),
      blindSpots: blindSpots.slice(0, 8),
    };
  }

  /**
   * "Safe to Listen?" matcher for Spotify / Apple Podcasts / YouTube podcast episode titles.
   */
  function matchPodcastEpisode(index, rawEpisodeTitle) {
    if (!index || !rawEpisodeTitle) return { verdict: 'UNKNOWN', film: null, label: '' };
    let cleaned = String(rawEpisodeTitle).trim();

    // Strip common podcast prefixes/suffixes
    cleaned = cleaned
      .replace(/^#?\d+[\s:.-]+/, '')
      .replace(/^(the rewatchables|the big picture|blank check|unspooled|how did this get made\??|hdtgm|what went wrong)\s*[:\-–—|]\s*/i, '')
      .replace(/\s*[:\-–—|]\s*(the rewatchables|the big picture|blank check|unspooled|hdtgm|what went wrong).*$/i, '')
      .replace(/\s+with\s+[A-Z][\w\s.,&]+$/i, '')
      .replace(/\s*\(live.*?\)/gi, '')
      .replace(/\s*\(minisode.*?\)/gi, '')
      .replace(/\s*['"‘’“”]/g, ' ')
      .trim();

    // Try exact quoted film title first if present in raw title, e.g. 'Heat' With Bill Simmons
    const quotedMatch = String(rawEpisodeTitle).match(/[‘'“"]([^‘'“"]{2,60})[’'”"]/);
    const candidates = [];
    if (quotedMatch) candidates.push(quotedMatch[1].trim());
    candidates.push(cleaned);

    // Also try splitting on dash/colon/pipe
    for (const part of cleaned.split(/\s*[:\-–—|]\s*/)) {
      const p = part.trim();
      if (p.length >= 2 && p.length <= 70) candidates.push(p);
    }

    for (const cand of candidates) {
      const hit = lookupFilm(index, { title: cand });
      if (hit && hit.matched) {
        if (hit.status === 'WATCHED') {
          return {
            verdict: 'SAFE_SEEN',
            film: hit,
            label: `Seen It — Safe to Listen`,
            shortLabel: `✅ Safe (${hit.title})`,
          };
        }
        if (hit.status === 'UP_NEXT') {
          return {
            verdict: 'UP_NEXT',
            film: hit,
            label: `Unseen — On Your Up Next`,
            shortLabel: `⭐ Up Next (${hit.title})`,
          };
        }
        if (hit.status === 'WATCHLIST') {
          return {
            verdict: 'WATCHLIST',
            film: hit,
            label: `Unseen — On Your Watchlist`,
            shortLabel: `📋 Watchlist (${hit.title})`,
          };
        }
        return {
          verdict: 'UNSEEN_KNOWN',
          film: hit,
          label: `Unseen — Watch Before Listening?`,
          shortLabel: `⚠️ Unseen (${hit.title})`,
        };
      }
    }

    return { verdict: 'UNKNOWN', film: null, label: '' };
  }

  /**
   * Extract a short surrounding quote around a movie title inside raw page text.
   */
  function extractQuoteAround(rawText, title) {
    if (!rawText || !title) return '';
    const idx = rawText.toLowerCase().indexOf(title.toLowerCase());
    if (idx === -1) return '';
    const start = Math.max(0, idx - 75);
    const end = Math.min(rawText.length, idx + title.length + 115);
    let snippet = rawText.slice(start, end).replace(/\s+/g, ' ').trim();
    if (start > 0) snippet = '…' + snippet;
    if (end < rawText.length) snippet = snippet + '…';
    return snippet;
  }

  const NON_TITLE_WORDS_RE = /\b(?:i|im|i'm|ive|i've|you|your|you're|we|they|this|that|these|those|here|there|lol|lmao|haha|omg|idk|imo|tbh|btw|actually|literally|honestly|definitely|probably|maybe|someone|anyone|everyone|something|nothing|really|pretty|very|much|more|most|some|many|also|just|like|think|thought|watch|watched|watching|seen|see|saw|check|recommend|recommended|seconding|agree|agreed|reply|comment|thanks|thank|same|yes|yeah|yep|no|nope|whoa|nice|true|cool|great|good|bad|wild|wow)\b/i;

  function isPlausibleStandaloneTitle(title) {
    if (!title || title.length < 2 || title.length > 60) return false;
    if (/[?!]/.test(title) && !/^(?:who|what|why|where|when|how)\b/i.test(title)) return false;
    if (!/^[A-Z0-9\[]/.test(title)) return false;
    const words = title.trim().split(/\s+/);
    if (words.length > 6) return false;
    if (words.length === 1) {
      const norm = normalizeTitle(title);
      if (!norm || norm.length < 3) return false;
    }
    if (NON_TITLE_WORDS_RE.test(title)) return false;
    return true;
  }

  function parseLooseTitleAndYear(index, raw) {
    const strict = parseTitleAndYear(raw);
    if (strict.year) return strict;
    const text = strict.title;
    if (!text) return strict;

    // Bare trailing year: "Evil dead 2013" (only split if full string isn't already a catalog title like "Blade Runner 2049")
    const trailingMatch = text.match(/^(.+?)\s+((?:19[2-9]\d|20[0-3]\d))$/);
    if (trailingMatch && trailingMatch[1].trim().length >= 2) {
      const fullHit = lookupFilm(index, { title: text });
      if (!fullHit || !fullHit.matched) {
        return { title: trailingMatch[1].trim(), year: parseInt(trailingMatch[2], 10) };
      }
    }

    // Leading year: "2006 Pulse" or "2006 Pulse American remake"
    const leadingMatch = text.match(/^((?:19[2-9]\d|20[0-3]\d))\s+([A-Z\["“‘].+?)(?:\s+(?:american|us|uk|japanese|korean|original|remake|version|film|movie).*)$/i)
      || text.match(/^((?:19[2-9]\d|20[0-3]\d))\s+([A-Z\["“‘].{1,45})$/);
    if (leadingMatch) {
      const fullHit = lookupFilm(index, { title: text });
      if (!fullHit || !fullHit.matched) {
        return { title: leadingMatch[2].trim(), year: parseInt(leadingMatch[1], 10) };
      }
    }

    return strict;
  }

  /**
   * Scan a webpage's text + DOM hints (headings, links, italics, bold, standalone lines) for movies.
   * Built with strict false-positive guards so Reddit threads and "Best Of" lists stay crisp.
   */
  function scanPageText(index, payload) {
    const text = String((payload && payload.text) || '');
    const titleHints = Array.isArray(payload && payload.titleHints) ? payload.titleHints : [];
    const lineHints = Array.isArray(payload && payload.lineHints) ? payload.lineHints : [];
    const foundMap = new Map();
    const unindexedCandidates = [];
    const seenCandidateNorms = new Set();

    function recordHit(hit, snippet, confidence) {
      if (!hit || !hit.norm) return;
      const existing = foundMap.get(hit.norm);
      if (!existing || confidence > existing.confidence) {
        foundMap.set(hit.norm, {
          ...hit,
          snippet: snippet || (existing && existing.snippet) || extractQuoteAround(text, hit.title),
          confidence,
        });
      }
    }

    function addCandidate(title, year, snippet) {
      const norm = normalizeTitle(title);
      if (!norm || foundMap.has(norm) || seenCandidateNorms.has(norm)) return;
      if (/^(january|february|march|april|may|june|july|august|september|october|november|december|season|episode|part|volume)$/i.test(title)) return;
      seenCandidateNorms.add(norm);
      unindexedCandidates.push({
        title: title.trim(),
        year: year || null,
        norm,
        snippet: snippet || extractQuoteAround(text, title),
      });
    }

    // Pass 1A: High-signal DOM hints (italics, links, headings, bold, list items)
    for (const rawHint of titleHints) {
      if (!rawHint || rawHint.length < 2 || rawHint.length > 90) continue;
      const parsed = parseLooseTitleAndYear(index, rawHint);
      if (!parsed.title || parsed.title.length < 2) continue;
      const norm = normalizeTitle(parsed.title);
      if (!norm) continue;

      const words = norm.split(' ');
      if (words.length === 1 && AMBIGUOUS_SINGLE_WORDS.has(norm) && !parsed.year) {
        continue;
      }

      const hit = lookupFilm(index, { title: parsed.title, year: parsed.year });
      if (hit && hit.matched) {
        recordHit(hit, extractQuoteAround(text, parsed.title), parsed.year ? 100 : 90);
      } else if (parsed.year && parsed.year >= 1920 && parsed.year <= 2030) {
        addCandidate(parsed.title, parsed.year);
      }
    }

    // Pass 1B: Standalone lines from comments/articles (e.g. "Smile.", "Evil dead 2013", "The thing", "REC.")
    for (const rawLine of lineHints) {
      if (!rawLine || rawLine.length < 2 || rawLine.length > 65) continue;
      const parsed = parseLooseTitleAndYear(index, rawLine);
      if (!parsed.title || parsed.title.length < 2) continue;
      const norm = normalizeTitle(parsed.title);
      if (!norm) continue;

      const words = norm.split(' ');
      if (words.length === 1 && !parsed.year && (!/^[A-Z]/.test(parsed.title) || NON_TITLE_WORDS_RE.test(parsed.title))) {
        continue;
      }

      const hit = lookupFilm(index, { title: parsed.title, year: parsed.year });
      if (hit && hit.matched) {
        recordHit(hit, extractQuoteAround(text, parsed.title), parsed.year ? 98 : 88);
      } else if (parsed.year && parsed.year >= 1920 && parsed.year <= 2030) {
        addCandidate(parsed.title, parsed.year);
      } else if (isPlausibleStandaloneTitle(parsed.title)) {
        addCandidate(parsed.title, null);
      }
    }

    // Pass 2A: Explicit "Title (YYYY)" or "[Title] (YYYY)" mentions anywhere in prose
    const titleYearRegex = /(?:^|[\s"“‘(•\-—])([\[A-Z0-9][A-Za-z0-9'’:&\-.,!?\[\] ]{1,55}?)\s*\(((?:19|20)\d{2})\)/g;
    let m;
    while ((m = titleYearRegex.exec(text)) !== null) {
      const candTitle = m[1].trim().replace(/^[\d.\s]+/, '');
      const candYear = parseInt(m[2], 10);
      if (!candTitle || candTitle.length < 2 || candTitle.length > 60) continue;
      const norm = normalizeTitle(candTitle);
      if (!norm) continue;
      const hit = lookupFilm(index, { title: candTitle, year: candYear });
      if (hit && hit.matched) {
        recordHit(hit, extractQuoteAround(text, candTitle), 98);
      } else {
        addCandidate(candTitle, candYear);
      }
    }

    // Pass 2B: "YYYY Title remake/version/film" in prose (e.g. "2006 Pulse American remake")
    const leadingYearProseRe = /\b((?:19[2-9]\d|20[0-3]\d))\s+([A-Z][A-Za-z0-9'’:&\-]{1,35}(?:\s+[A-Z][A-Za-z0-9'’:&\-]{1,20}){0,3}?)(?=\s+(?:american|us|uk|japanese|korean|original|remake|version|film|movie)\b)/gi;
    while ((m = leadingYearProseRe.exec(text)) !== null) {
      const candYear = parseInt(m[1], 10);
      const candTitle = m[2].trim();
      if (!candTitle || candTitle.length < 2 || !/^[A-Z]/.test(candTitle)) continue;
      const hit = lookupFilm(index, { title: candTitle, year: candYear });
      if (hit && hit.matched) {
        recordHit(hit, extractQuoteAround(text, candTitle), 95);
      } else {
        addCandidate(candTitle, candYear);
      }
    }

    // Pass 3: Fast catalog scan against normalized prose for unambiguous multi-word or distinctive titles
    if (text.length > 0 && text.length <= 250000) {
      const paddedNormText = ' ' + normalizeTitle(text) + ' ';
      for (const [norm, cat] of index.catalogByNorm.entries()) {
        if (foundMap.has(norm)) continue;
        const words = norm.split(' ');
        // Guard against single-word false positives in freeform prose
        if (words.length === 1) {
          if (norm.length < 5 || AMBIGUOUS_SINGLE_WORDS.has(norm)) continue;
          // Require capitalized or ALL-CAPS occurrence in original text for 1-word non-dictionary titles
          const capRe = new RegExp('\\b(?:' + escapeRegex(cat.title) + '|' + escapeRegex(cat.title.toUpperCase()) + ')\\b');
          if (!capRe.test(text)) continue;
        } else if (words.length === 2 && norm.length < 11) {
          // Short 2-word titles like "Get Out", "The Fly", "The Thing", "Evil Dead" -> require leading capital (allows "Evil dead", "THE THING")
          const match = text.match(new RegExp('\\b' + escapeRegex(cat.title) + '\\b', 'i'));
          if (!match || !/^[A-Z]/.test(match[0])) continue;
        }

        if (paddedNormText.includes(' ' + norm + ' ')) {
          const hit = lookupFilm(index, { title: cat.title, year: cat.year, tmdbId: cat.tmdbId });
          if (hit && hit.matched) {
            recordHit(hit, extractQuoteAround(text, cat.title), words.length >= 2 ? 85 : 75);
          }
        }
      }
    }

    const all = Array.from(foundMap.values());
    const upNextOrWatchlist = [];
    const onListsOrPodcasts = [];
    const watched = [];

    for (const item of all) {
      if (item.status === 'WATCHED') {
        watched.push(item);
      } else if (item.status === 'UP_NEXT' || item.status === 'WATCHLIST') {
        upNextOrWatchlist.push(item);
      } else {
        onListsOrPodcasts.push(item);
      }
    }

    const sortBySignal = (a, b) =>
      (b.playlists.length + b.podcasts.length) - (a.playlists.length + a.podcasts.length) ||
      b.confidence - a.confidence ||
      a.title.localeCompare(b.title);

    upNextOrWatchlist.sort((a, b) => (b.status === 'UP_NEXT' ? 1 : 0) - (a.status === 'UP_NEXT' ? 1 : 0) || sortBySignal(a, b));
    onListsOrPodcasts.sort(sortBySignal);
    watched.sort((a, b) => String((b.watchedEntry && b.watchedEntry.watchedDate) || '').localeCompare(String((a.watchedEntry && a.watchedEntry.watchedDate) || '')));

    return {
      totalMatched: all.length,
      upNextOrWatchlist,
      onListsOrPodcasts,
      watched,
      unindexedCandidates: unindexedCandidates.slice(0, 40),
    };
  }

  /**
   * Detect which streaming service domain the current URL belongs to.
   */
  function detectStreamingSite(urlStr, userServices) {
    if (!urlStr) return null;
    let host = '';
    let path = '';
    try {
      const u = new URL(urlStr);
      host = u.hostname.toLowerCase();
      path = u.pathname.toLowerCase();
    } catch {
      return null;
    }
    const services = Array.isArray(userServices) && userServices.length ? userServices : DEFAULT_SERVICES;
    for (const s of services) {
      for (const dom of s.domains || []) {
        if (host === dom || host.endsWith('.' + dom)) {
          if (dom === 'amazon.com' && !path.includes('/gp/video') && !path.includes('/detail/')) {
            continue;
          }
          return s;
        }
      }
    }
    return null;
  }

  return {
    DEFAULT_CONFIG,
    DEFAULT_SERVICES,
    PODCAST_META,
    normalizeTitle,
    stripLeadingArticle,
    parseTitleAndYear,
    buildFilmIndex,
    lookupFilm,
    classifyProviders,
    calculateActorAgeAtRelease,
    summarizeActorFilmography,
    matchPodcastEpisode,
    extractQuoteAround,
    scanPageText,
    detectStreamingSite,
  };
});
