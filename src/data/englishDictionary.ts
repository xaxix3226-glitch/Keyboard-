const COMMON_WORDS = [
  'the', 'be', 'to', 'of', 'and', 'a', 'in', 'that', 'have', 'it',
  'for', 'not', 'on', 'with', 'he', 'as', 'you', 'do', 'at', 'this',
  'but', 'his', 'by', 'from', 'they', 'we', 'say', 'her', 'she', 'or',
  'an', 'will', 'my', 'one', 'all', 'would', 'there', 'their', 'what', 'so',
  'up', 'out', 'if', 'about', 'who', 'get', 'which', 'go', 'me', 'when',
  'make', 'can', 'like', 'time', 'no', 'just', 'him', 'know', 'take', 'people',
  'into', 'year', 'your', 'good', 'some', 'could', 'them', 'see', 'other', 'than',
  'then', 'now', 'look', 'only', 'come', 'its', 'over', 'think', 'also', 'back',
  'after', 'use', 'two', 'how', 'our', 'work', 'first', 'well', 'way', 'even',
  'new', 'want', 'because', 'any', 'these', 'give', 'day', 'most', 'us', 'is',
  'are', 'was', 'were', 'been', 'being', 'hello', 'thanks', 'thank', 'please', 'yes',
  'sure', 'great', 'awesome', 'happy', 'ready', 'today', 'tomorrow', 'yesterday', 'morning', 'afternoon',
  'evening', 'night', 'meeting', 'message', 'email', 'call', 'phone', 'home', 'office', 'friend',
  'family', 'team', 'project', 'app', 'keyboard', 'voice', 'text', 'copy', 'paste', 'save',
  'open', 'close', 'start', 'stop', 'send', 'help', 'keep', 'find', 'here', 'where',
  'why', 'still', 'right', 'left', 'always', 'never', 'maybe', 'really', 'actually', 'before',
  'between', 'under', 'while', 'through', 'around', 'every', 'should', 'might', 'must', 'better',
  'best', 'fast', 'slow', 'calm', 'clean', 'dark', 'light', 'offline', 'english', 'stream',
  'listen', 'record', 'speak', 'word', 'words', 'sentence', 'line', 'note', 'notes', 'quick',
  'simple', 'easy', 'hard', 'clear', 'long', 'short', 'small', 'large', 'next', 'last',
  'again', 'more', 'less', 'much', 'many', 'very', 'done', 'wait', 'check', 'update',
  'build', 'share', 'write', 'read', 'type', 'typing', 'tap', 'press', 'hold', 'button',
  'screen', 'menu', 'delete', 'pin', 'history', 'clipboard', 'search', 'settings', 'download', 'model',
  'finish', 'transcript', 'dictation', 'queue', 'android', 'kotlin', 'moonshine', 'audio', 'speech', 'local',
];

const WORD_SET = new Set(COMMON_WORDS);

const COMMON_CORRECTIONS: Record<string, string> = {
  teh: 'the',
  recieve: 'receive',
  seperate: 'separate',
  definately: 'definitely',
  occured: 'occurred',
  untill: 'until',
  wich: 'which',
  becuase: 'because',
  adn: 'and',
  taht: 'that',
  wiht: 'with',
  thsi: 'this',
  fo: 'of',
  dont: "don't",
  cant: "can't",
  wont: "won't",
  didnt: "didn't",
  doesnt: "doesn't",
  isnt: "isn't",
  wasnt: "wasn't",
  arent: "aren't",
  im: "I'm",
  ive: "I've",
  ill: "I'll",
  youre: "you're",
  theyre: "they're",
  weve: "we've",
  thats: "that's",
  theres: "there's",
};

function matchCase(target: string, source: string): string {
  if (!source) return target;
  if (target.startsWith("I'")) return target;
  if (source.length > 1 && source === source.toUpperCase()) return target.toUpperCase();
  if (source[0] === source[0].toUpperCase()) {
    return target[0].toUpperCase() + target.slice(1);
  }
  return target;
}

function levenshtein(a: string, b: string, maxDist: number): number {
  const n = a.length;
  const m = b.length;
  let prev = Array.from({ length: m + 1 }, (_, i) => i);
  let curr = new Array<number>(m + 1);

  for (let i = 1; i <= n; i++) {
    curr[0] = i;
    let rowMin = curr[0];
    for (let j = 1; j <= m; j++) {
      const cost = a[i - 1] === b[j - 1] ? 0 : 1;
      curr[j] = Math.min(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost);
      if (curr[j] < rowMin) rowMin = curr[j];
    }
    if (rowMin > maxDist) return maxDist + 1;
    [prev, curr] = [curr, prev];
  }
  return prev[m];
}

export function autocorrectWord(word: string): string | null {
  if (word.length < 2) return null;
  const lower = word.toLowerCase();
  if (COMMON_CORRECTIONS[lower]) return matchCase(COMMON_CORRECTIONS[lower], word);
  if (WORD_SET.has(lower)) return null;

  let bestWord: string | null = null;
  let bestDist = lower.length <= 4 ? 1 : 2;

  for (const candidate of COMMON_WORDS) {
    if (Math.abs(candidate.length - lower.length) > bestDist) continue;
    const d = levenshtein(lower, candidate, bestDist);
    if (d <= bestDist) {
      bestDist = d;
      bestWord = candidate;
      if (d === 1) break;
    }
  }
  return bestWord ? matchCase(bestWord, word) : null;
}

export function getSuggestions(prefix: string, limit = 3): string[] {
  const clean = prefix.trim().toLowerCase();
  if (!clean) return ['I', 'The', 'Thanks'].slice(0, limit);

  const out: string[] = [];
  const seen = new Set<string>();

  const push = (w: string) => {
    if (!seen.has(w.toLowerCase())) {
      seen.add(w.toLowerCase());
      out.push(w);
    }
  };

  if (COMMON_CORRECTIONS[clean]) {
    push(matchCase(COMMON_CORRECTIONS[clean], prefix));
  }

  for (const word of COMMON_WORDS) {
    if (word.startsWith(clean)) {
      push(matchCase(word, prefix));
      if (out.length >= limit) return out;
    }
  }

  if (clean.length >= 3 && !WORD_SET.has(clean)) {
    const corr = autocorrectWord(prefix);
    if (corr) push(corr);
  }

  return out.slice(0, limit);
}
