"""Adds up the matches bots played by themselves (TuneGameTest writes a line for each): how long, who won, souls and items by the minute.

    python tools/tune.py <tune.jsonl> [more of them]
"""
import collections
import json
import statistics as st
import sys

matches = [json.loads(line) for path in sys.argv[1:] for line in open(path, encoding='utf-8') if line.strip()]
if not matches:
    sys.exit('no matches')
minutes = sorted(m['seconds'] / 60 for m in matches)
n = len(matches)
inside = sum(15 <= x <= 25 for x in minutes)
print(f"{n} matches: {minutes[0]:.1f} to {minutes[-1]:.1f} minutes, half of them under {st.median(minutes):.1f}; {inside} between 15 and 25; {st.mean(m['took'] for m in matches):.0f} s each to play")
wins = collections.Counter(m['winner'] or 'nobody' for m in matches)
heroes = sorted({h for m in matches for h in m['kills']})
print('wins:  ' + ', '.join(f"{h.lower()} {wins[h]} ({100 * wins[h] / n:.0f}%)" for h in heroes) + (f", nobody {wins['nobody']}" if wins['nobody'] else ''))
print('kills: ' + ', '.join(f"{h.lower()} {st.mean(m['kills'][h] for m in matches):.1f}" for h in heroes))
print(f"longest without a blow: {st.median(m['quietest'] for m in matches):.0f} s, at most {max(m['quietest'] for m in matches)}; stood still for 20 s: {st.mean(m['stuck'] for m in matches):.1f} times, at most {max(m['stuckest'] for m in matches)} s")
for at in (4, 8, 12):
    now = [m['minutes'][at - 1] for m in matches if len(m['minutes']) >= at]
    if now:
        print(f"minute {at}: " + ', '.join(f"{h.lower()} {st.mean(one[h]['souls'] for one in now):.0f} souls, down {st.mean(one[h]['falls'] for one in now):.1f}" for h in heroes))
for name in ('captain', 'warden', 'wither', 'dragon'):
    down = [b for m in matches for b in m.get('bosses', []) if b['name'] == name]
    if down:
        by = collections.Counter(b['by'].lower() or 'nobody' for b in down)
        print(f"{name}: in {len(down)} of {n}, came at {st.mean(b['came'] for b in down) / 60:.1f} min, lasted {st.mean(b['fell'] - b['came'] for b in down):.0f} s ({min(b['fell'] - b['came'] for b in down)} to {max(b['fell'] - b['came'] for b in down)}), "
              f"weakened {sum(b['fading'] for b in down)} times; by " + ', '.join(f"{k} {v}" for k, v in by.most_common()))
if any('followers' in m for m in matches):
    print(f"followers that turned up: {st.mean(m.get('followers', 0) for m in matches):.0f} a match")
hits = collections.Counter()
for m in matches:
    hits.update(m.get('damage', {}))
print('to one another, a match: ' + '; '.join(f"{h.lower()} " + ', '.join(f"{k.split()[1].lower()} {v / n:.0f}" for k, v in sorted(hits.items()) if k.split()[0] == h) for h in heroes))
did = collections.Counter()
for m in matches:
    did.update(m['doing'])
print('doing: ' + ', '.join(f"{k} {100 * v / sum(did.values()):.0f}%" for k, v in did.most_common()))
print('minute  matches  in   souls: least middle most   items  worn frogs  falls')
for i in range(max(len(m['minutes']) for m in matches)):
    now = [m['minutes'][i] for m in matches if len(m['minutes']) > i]
    alive = [[x for x in one.values() if x['in']] for one in now]
    souls = [sorted(x['souls'] for x in one) for one in alive if one]
    if not souls:
        break
    print(f"{i + 1:6} {len(now):8} {st.mean(len(a) for a in alive):4.1f} {st.mean(s[0] for s in souls):12.0f} {st.mean(st.median(s) for s in souls):6.0f} {st.mean(s[-1] for s in souls):5.0f} "
          f"{st.mean(x['items'] for a in alive for x in a):7.1f} {st.mean(x.get('worn', 0) for a in alive for x in a):5.1f} {st.mean(x.get('frogs', 0) for a in alive for x in a):5.1f} {st.mean(sum(x['falls'] for x in one.values()) for one in now):6.1f}")
