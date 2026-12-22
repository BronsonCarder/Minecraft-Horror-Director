"""Offline JDK 21 verification. Reads reference JARs as data via javap."""
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile
import audit

ROOT = audit.ROOT
PROBE = ROOT / 'probe' / 'src'
PKG = Path('dev/horrordirector/audio')
# These are observations in the reference builds. A symbol match alone cannot prove
# a hook is safe or that a mod's own mixins apply after remapping.
SYMBOLS = {
    'ancientbuilders': {
        'AncientBuildersMod': ['EndContent.singlePlayer:', 'guideMessagesEnabled:', 'GuideVoice.tick:'],
        'GuideVoice': ['GuideCadence.due:', 'GuideCadence.tick:', 'Method sendGuideLine:',
                       'class_3222.method_43496:'],
        'EndState': ['EndProgress.guideTicks:', 'String guideTicks'],
        'ReleaseAftermath': ['EndProgress$Ending.RELEASE:', 'bipush        40', 'Stream.anyMatch:']
    },
    'thehollow': {
        'SoundEngineVolumeMixin': ['HollowAudioController.duckMultiplierFor:'],
        'EventGate': ['ready(java.util.UUID, long)', 'eventGlobalGapTicks:'],
        **{name: ['EventGate.ready:', 'EventGate.note:'] for name in
           ['StarterDirector','PeekDirector','WhispererDirector','PeriodicSpawner']}
    },
    'whiteenderman': {'WhiteEnderman': ['onEntityJoinLevel(', 'WHITE_ENDERMAN_CHANCE:',
                                        'method_8649:']},
    'distantfriends': {'DistantFriend': ['checkFriendSpawn('], 'FriendRegistry': ['String friend']},
    'horror_weather': {'HorrorWeatherSavedData': ['tickWeather(', ' start(', ' stop(', ' type()'],
                       'HorrorWeatherController': ['HorrorWeatherNetwork.syncLevel:']},
    'echoprotocol': {'EchoEventDirector': ['canRunEvent(', 'spawnThreadEvent(', 'spawnDirectedEvent(',
                                         'playAudioResidue(', 'cleanupActiveEchoes(']},
    'serversidehorror': {'CommonClass': ['addFakeJoiner(', 'fakeJoinerLeave(', 'fakeMining(',
                                        'TO_BE_JUMP_SCARED', 'TORCHES_TO_BE_REPLACED']},
    'claustrophobia': {'PlayerMixin': ['RunStepSounds(', 'ClientPlayNetworking.send:',
                                       'SpawnMinerC2SPayload','SpawnHeadC2SPayload'],
                       'ModPackets': ['registerServer(']},
    'mutantmonsters': {'BiomeModificationsHandler': ['registerMutantSpawn('],
                       'SpawningPreventionHandler': ['onEntitySpawn(']},
    'echoesofantiquity': {'GravityAnchorSounds':['startHum('], 'VoidPedestalManager':['isSuppressed(']}
}

def run(*args):
    return subprocess.run(args, check=True, text=True, stdout=subprocess.PIPE).stdout

def verify_symbols(jar, mod, archive):
    chosen = SYMBOLS[mod]
    names = [p[:-6].replace('/', '.') for p in archive.namelist()
             if p.endswith('.class') and Path(p).stem in chosen]
    audit.require(len(names) == len(chosen), mod + ' class inventory changed')
    output = run('java', '-m', 'jdk.jdeps/com.sun.tools.javap.Main',
                 '-p', '-c', '-classpath', jar, *names)
    count = 0
    for name, expected in chosen.items():
        header = 'Compiled from "' + name + '.java"'
        audit.require(header in output, name)
        body = output.split(header,1)[1].split('Compiled from "',1)[0]
        for symbol in expected:
            audit.require(' '.join(symbol.split()) in ' '.join(body.split()), name + ' missing ' + symbol)
            count += 1
    if mod == 'ancientbuilders':
        mapping = json.loads(archive.read('ancientbuilders-refmap.json'))['mappings']
        for mixin, target in [('ReleaseFunctionMixin', 'class_8862;method_54851('),
                              ('ReleaseSpawnMixin', 'class_3218;method_14175(')]:
            selectors = mapping['com/ancientbuilders/mod/compat/' + mixin].values()
            audit.require(any(target in s for s in selectors), mixin)
            count += 1
    return count

def verify_starts(archive):
    """Match the four exact start functions and their distinctive anchor tags."""
    for kind in ('creeping','lurking','stalking','nightmare'):
        text = archive.read(f'data/watching/function/events/sightings/{kind}.mcfunction').decode()
        summons = [s for s in text.splitlines() if 'summon armor_stand ' in s and not s.lstrip().startswith('#')]
        audit.require(len(summons)==(4 if kind=='nightmare' else 1), kind+' anchor count changed')
        for line in summons:
            for tag in ('"spread"','"herobrine"','"herobrineEntity"','"'+kind+'"'):
                audit.require(tag in line, kind+' missing '+tag)
    print('Matched all seven armor stand summons across the four managed Fog starts.')


def main():
    with TemporaryDirectory() as tmp:
        package = Path('dev/horrordirector/core')
        run('java','-m','jdk.compiler/com.sun.tools.javac.Main','-Xlint:all','-d',tmp,
            *(ROOT/'src/main/java'/package).glob('*.java'), ROOT/'src/test/java'/package/'DirectorTest.java')
        subprocess.run(['java','-cp',tmp,'dev.horrordirector.core.DirectorTest'],cwd=ROOT,check=True)
        run('java','-m','jdk.compiler/com.sun.tools.javac.Main','-d',tmp,
            PROBE/'main/java'/PKG/'Routes.java', PROBE/'test/java'/PKG/'RoutesTest.java')
        print(run('java','-cp',tmp,'dev.horrordirector.audio.RoutesTest').strip())
    for file in [*(PROBE/'main/resources').glob('*.json'), *(ROOT/'src/main/resources').glob('*.json')]:
        json.loads(file.read_text())
    if not sys.argv[1:]:
        return
    paths = [Path(p) for p in sys.argv[1:]]
    subprocess.run([sys.executable, ROOT/'tools/audit.py', '--full', *paths], check=True)
    checks = 0
    for item in paths:
        for jar in item.rglob('*.jar') if item.is_dir() else [item]:
            with ZipFile(jar) as archive:
                if 'fabric.mod.json' not in archive.namelist():
                    continue
                mod = json.loads(archive.read('fabric.mod.json'))['id']
                if mod == 'watching':
                    verify_starts(archive)
                if mod in SYMBOLS:
                    checks += verify_symbols(jar, mod, archive)
    print(f'Passed {checks} bytecode and refmap checks.')

if __name__ == '__main__':
    main()
