"""How well players saw each other in a run of play-together.ps1 -Course: python tools/seen.py <the run's folder>

Each client wrote down where its own hero was after every step ("me") and, at every frame, where it drew the others and at which of
their steps ("saw"). Compares the two: how far what was drawn is from where they really were at that step, in blocks."""
import pathlib
import sys

run = pathlib.Path(sys.argv[1])
paths, saws = {}, {}
for file in sorted(run.glob("*/trace.csv")):
    who = "Tester" + file.parent.name
    path, saw = paths.setdefault(who, {}), saws.setdefault(who, [])
    for line in file.read_text().splitlines():
        if line.count(",") != 5 or not line.rsplit(",", 1)[1].count("."):  # cut off when the client stopped
            continue
        what, session, step, x, y, z = line.split(",")
        at = (float(x), float(y), float(z))
        if what == "me":
            path[int(session), round(float(step))] = at
        else:
            saw.append((what[4:], int(session), float(step), at))


def apart(a, b):
    return sum((p - q) ** 2 for p, q in zip(a, b)) ** 0.5


def settled(path, session, step):
    """Not just before they were put somewhere else: the server does it up to a third of a second before their own game hears of it.
    Nor just after: it may be a few steps before others hear of it."""
    way = [path[session, i] for i in range(int(step) - 6, int(step) + 21) if (session, i) in path]
    # Their own game may begin anew there before it hears of it.
    if (session, int(step) + 20) not in path:
        way += [at for (s, _), at in path.items() if s == session + 1][:1]
    return all(apart(a, b) < 1 for a, b in zip(way, way[1:]))


bad = not saws
for watcher, saw in saws.items():
    for other in sorted({s[0] for s in saw}):
        off, jumps, last = [], 0, None
        for name, session, step, at in saw:
            if name != other:
                continue
            a, b = paths[other].get((session, int(step))), paths[other].get((session, int(step) + 1))
            if a is None or b is None or not settled(paths[other], session, step):
                continue
            t = step - int(step)
            off.append((apart(at, [p + (q - p) * t for p, q in zip(a, b)]), session, round(step, 1), at))
        off.sort()
        if len(off) < 100:
            print(f"{watcher} hardly saw {other}: {len(off)} frames")
            bad = True
            continue
        print(f"{watcher} saw {other} in {len(off)} frames: half within {off[len(off) // 2][0]:.3f} blocks, 99% within {off[len(off) * 99 // 100][0]:.3f}, all within {off[-1][0]:.3f}")
        if off[-1][0] > 0.3:
            print("  furthest off (blocks, session, step, where):", *off[-4:])
            bad = True
sys.exit(bad)
