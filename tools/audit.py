"""Read-only Phase 0 scan. No Minecraft or mod code is loaded or executed."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
from zipfile import ZipFile, BadZipFile

ROOT = Path(__file__).resolve().parents[1]
LOCK = ROOT / 'docs' / 'builds.json'
FUNCTION = re.compile(r'data/([^/]+)/function/(.+)\.mcfunction')
CALL = re.compile(r'(?:^|\srun )(?P<scheduled>schedule )?function (?P<id>[^\s]+)')
STARTS = {
    'sightings/stalking', 'sightings/lurking', 'sightings/creeping', 'sightings/nightmare',
    'door_open/create_door_ghost', 'sounds/footsteps', 'relighting_shrine/relight',
    'chilled_candles/try_douse', 'torch_break/try_break', 'burning_base/try_burn',
    'dreadful_donation/try_donate', 'crimson_curse/try_curse'
}

def role(fid):
    ns, path = fid.split(':')
    if ns == 'fromthefog' and path.startswith('admin/'):
        return 'admin'
    if ns != 'watching':
        return 'unknown'
    if path.startswith('config/'):
        return 'config'
    if path in ('check', 'main/ticks/lb', 'events/sightings/test', 'events/special/lb/no_glowstone'):
        return 'diagnostic'
    if path == 'main/reload':
        return 'initialization'
    if path in ('main/20tick', 'main/40tick', 'main/600tick') or path.startswith('events/scheduled/'):
        return 'recurring'
    if path in ('main/ticks/leafless_check', 'main/ticks/torch_check'):
        return 'structure'
    if path in ('main/tick', 'main/ticks/everyone', 'main/ticks/20ticks/everyone',
                'main/ticks/20ticks/logged_markers', 'events/general/slept', 'events/start_events'):
        return 'dispatch-or-state'
    if path == 'events/block_detection/technical/placed_fire/found_shrine':
        return 'mixed-shrine'
    if path == 'events/ghost_miner/start_mining':
        return 'start-and-resume'
    if path.startswith('events/') and path[7:] in STARTS:
        return 'start-candidate'
    if path.startswith(('events/general/kill/', 'events/general/scoreboards/')) or path in (
            'events/angry_wolf/stop_anger', 'events/block_detection/technical/remove_traces',
            'events/sightings/despawn'):
        return 'cleanup'
    if path.startswith(('events/advancements/', 'events/block_detection/')):
        return 'tracking'
    if path.startswith('events/sightings/chances/'):
        return 'selection'
    if path.startswith(('events/ghost_miner/', 'events/sightings/', 'events/sounds/',
                        'events/crimson_curse/', 'events/angry_wolf/', 'events/door_open/',
                        'events/burning_base/', 'events/chilled_candles/', 'events/torch_break/',
                        'events/dreadful_donation/', 'main/ticks/')):
        return 'continuation-or-effect'
    return 'unknown'

def reachable(roots, graph, blocked=()):
    visited, todo = set(), list(roots)
    while todo:
        fid = todo.pop()
        if fid not in visited and fid not in blocked:
            visited.add(fid)
            todo.extend(graph.get(fid, ()))
    return visited

def fog(archive):
    funcs, edges, roots, rewards = {}, [], {}, {}
    for name in sorted(archive.namelist()):
        match = FUNCTION.fullmatch(name)
        if match:
            fid = ':'.join(match.groups())
            lines = archive.read(name).decode('utf-8-sig').splitlines()
            funcs[fid] = role(fid)
            for num, text in enumerate(lines, 1):
                text = text.strip()
                if not text or text.startswith('#') or not text.startswith(('function ', 'schedule function ', 'execute ')):
                    continue
                call = CALL.search(text)
                if call:
                    edges.append((fid, num, 'schedule' if call['scheduled'] else 'call', call['id']))
        elif name in ('data/minecraft/tags/function/load.json','data/minecraft/tags/function/tick.json'):
            roots[name] = json.loads(archive.read(name))['values']
        elif '/advancement/' in name and name.endswith('.json'):
            reward = json.loads(archive.read(name)).get('rewards', {}).get('function')
            if reward:
                rewards[name] = reward
    graph = {k: set() for k in funcs}
    for source, _, _, dest in edges:
        graph[source].add(dest)
    starts = {fid for fid, label in funcs.items() if label == 'start-candidate'}
    entry = {fid for ids in roots.values() for fid in ids} | set(rewards.values())
    recurs = {s for s, _, kind, d in edges if s == d and kind == 'schedule'}
    unknown = sorted((entry | {edge[-1] for edge in edges}) - set(funcs))
    live = reachable(entry, graph)
    # Marker callbacks can run on already-existing entities. Reachability is not execution.
    residual = reachable(entry, graph, starts)
    return dict(functions=funcs, calls=edges, roots=roots, rewards=rewards,
                self_schedules=sorted(recurs), unresolved=unknown,
                reachable=sorted(live), after_blocking_candidates=sorted(residual))

def scan(paths):
    result, report = {}, None
    for path in paths:
        with ZipFile(path) as archive:
            if 'fabric.mod.json' not in archive.namelist():
                continue
            data = json.loads(archive.read('fabric.mod.json'))
            mid = data['id']
            if mid in result:
                raise ValueError('Duplicate mod ID ' + mid)
            names = archive.namelist()
            with path.open('rb') as fh:
                digest = hashlib.file_digest(fh,'sha256').hexdigest()
            result[mid] = dict(version=data['version'], sha256=digest,
                               classes=sum(n.endswith('.class') for n in names),
                               oggs=sum(n.endswith('.ogg') for n in names))
            if mid == 'watching':
                report = fog(archive)
    return result, report

def require(test, message):
    if not test:
        raise ValueError(message)

def check_fog(graph):
    roles = graph['functions']
    require(len(roles) == 253 and Counter(k.split(':')[0] for k in roles) ==
            {'watching':239,'fromthefog':14}, 'function inventory changed')
    require('unknown' not in roles.values(), 'unclassified function')
    require(len(graph['rewards']) == 67, 'advancement rewards changed')
    require(len(graph['self_schedules']) == 9, 'recurring schedules changed')
    for fid in graph['self_schedules']:
        require(roles[fid] == 'recurring', fid)
    for fid in graph['rewards'].values():
        require(roles[fid] in {'tracking', 'dispatch-or-state'}, fid)
    require(not graph['unresolved'], 'unresolved function targets')
    require(len(graph['calls']) == 393, 'call sites changed')
    live = set(graph['reachable'])
    for path in STARTS:
        require('watching:events/' + path in live, path)
    residual = set(graph['after_blocking_candidates'])
    for path in ['main/reload','main/20tick','events/general/slept','events/block_detection/placed_fire',
                 'events/block_detection/technical/placed_fire/found_shrine','events/ghost_miner/start_mining']:
        require('watching:' + path in residual, path)
    require(any(e[2] == 'schedule' and e[3] == 'watching:events/ghost_miner/start_mining'
                for e in graph['calls']), 'miner reentry changed')

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('inputs', nargs='+', type=Path, help='JAR files or directories of JARs')
    parser.add_argument('--report', type=Path, help='write a JSON call graph and inventory to a new file')
    parser.add_argument('--full', action='store_true', help='require all reference builds')
    args = parser.parse_args()
    paths = set()
    for item in args.inputs:
        paths.update(item.rglob('*.jar') if item.is_dir() else [item])
    inventory, graph = scan(sorted(paths))
    baseline = json.loads(LOCK.read_text())
    require(inventory, 'no Fabric metadata found')
    problems = []
    for mid, row in sorted(inventory.items()):
        state = 'unreviewed' if mid not in baseline else 'match' if row == baseline[mid] else 'changed'
        print(f"{mid:22} {row['version']:18} {state}")
        if state == 'changed':
            problems.append(mid)
    if args.full:
        problems.extend(sorted(set(baseline)-set(inventory)))
    if graph:
        print('Function roles', dict(Counter(graph['functions'].values())))
        for name in ['calls','rewards','self_schedules','reachable','unresolved']:
            print(name, len(graph[name]))
        if inventory['watching'] == baseline['watching']:
            check_fog(graph)
        else:
            print('Unverified graph, labels are provisional')
    if args.report:
        with args.report.open('x',encoding='utf-8') as out:
            json.dump(dict(inventory=inventory, fog=graph),out,indent=2,sort_keys=True)
            out.write('\n')
    require(not problems, 'changed or missing reference builds: ' + ', '.join(problems))

if __name__ == '__main__':
    try:
        main()
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        raise SystemExit(str(error))
