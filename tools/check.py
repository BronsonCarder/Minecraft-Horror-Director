"""Offline JDK 21 verification. Reads reference JARs as data via javap."""
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile
import audit
import re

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
        'EventGate': ['public final class com.spooftify.thehollow.director.EventGate',
                      'public static boolean ready(java.util.UUID, long);',
                      'public static void note(java.util.UUID, long);', 'eventGlobalGapTicks:'],
        **{name: ['EventGate.ready:', 'EventGate.note:'] for name in
           ['StarterDirector','PeekDirector','WhispererDirector','PeriodicSpawner']}
    },
    'whiteenderman': {'WhiteEnderman': ['onEntityJoinLevel(', 'WHITE_ENDERMAN_CHANCE:',
                                        'method_8649:']},
    'distantfriends': {'DistantFriend': ['checkFriendSpawn('], 'FriendRegistry': ['String friend']},
    'horror_weather': {
        'HorrorWeatherSavedData': ['private boolean raining;', 'private int rainTime;',
            'public static com.teamcatboyz.horrorweather.HorrorWeatherSavedData get(net.minecraft.class_3218);',
            'public void tickWeather(', 'public void start(com.teamcatboyz.horrorweather.HorrorWeatherType, int);',
            'public void stop(int, int);', ' type()'],
        'HorrorWeatherController': ['HorrorWeatherNetwork.syncLevel:', 'HorrorWeatherSavedData.start:',
            'HorrorWeatherSavedData.stop:', 'HorrorWeatherSavedData.tickWeather:'],
        'HorrorWeatherEvents': ['ServerTickEvents.END_WORLD_TICK:', 'HorrorWeatherController.tick:']
    },
    'echoprotocol': {
        'EchoEventDirector': ['public final class dev.yeldos.echoprotocol.echo.EchoEventDirector',
            'private boolean canRunEvent(net.minecraft.class_3222, dev.yeldos.echoprotocol.stage.PlayerEchoState, dev.yeldos.echoprotocol.config.EchoConfig);',
            'private void registerEcho(net.minecraft.class_3222, dev.yeldos.echoprotocol.entity.EchoEntity);',
            'spawnThreadEvent(', 'spawnDirectedEvent(', 'playAudioResidue(', 'cleanupActiveEchoes('],
        'AudioResidueManager': ['public final class dev.yeldos.echoprotocol.audio.AudioResidueManager',
            'public boolean play(net.minecraft.class_3222, dev.yeldos.echoprotocol.config.EchoConfig, long, boolean, boolean);']
    },
    'serversidehorror': {'CommonClass': ['addFakeJoiner(', 'fakeJoinerLeave(', 'fakeMining(',
                                        'TO_BE_JUMP_SCARED', 'TORCHES_TO_BE_REPLACED']},
    'claustrophobia': {'PlayerMixin': ['RunStepSounds(', 'ClientPlayNetworking.send:',
                                       'SpawnMinerC2SPayload','SpawnHeadC2SPayload'],
                       'ModPackets': ['registerServer(']},
    'mutantmonsters': {'BiomeModificationsHandler': ['registerMutantSpawn('],
                       'ModEntityTypes': ['String mutant_zombie'],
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
    if mod == 'horror_weather':
        weather = output.split('public void tickWeather(',1)[1].split('\n\n',1)[0]
        # Decrement, branch away unless zero and toggle before choosing a family.
        audit.require(re.search(r'getfield +#\d+ +// Field rainTime:I\s+\d+: iconst_1\s+\d+: isub\s+'
                                r'\d+: dup_x1\s+\d+: putfield +#\d+ +// Field rainTime:I\s+\d+: ifne', weather),
                      'Weather countdown changed')
        audit.require(weather.index('Field thunderTime:I') < weather.index('Field rainTime:I')
                      < weather.index('Field raining:Z') < weather.index('HorrorWeatherFamily.random:'),
                      'Weather transition order changed')
        count += 2
    if mod == 'echoprotocol':
        tick = output.split('public void tick(net.minecraft.server.MinecraftServer,',1)[1].split('\n\n',1)[0]
        audit.require(tick.count('Method canRunEvent:') == 2 and
                      tick.index('Method cleanupActiveEchoes:') < tick.index('Method canRunEvent:')
                      < tick.index('Method spawnOriginal:') < tick.rindex('Method canRunEvent:')
                      < tick.index('Method spawnThreadEvent:') < tick.index('Method spawnDirectedEvent:'),
                      'Echo automatic checks no longer cover all three paths')
        audit.require(output.count('Method registerEcho:') == 6, 'Echo registration paths changed')
        audit.require('AudioResidueManager.play:(Lnet/minecraft/class_3222;Ldev/yeldos/echoprotocol/config/EchoConfig;JZZ)Z'
                      in output, 'Echo audio handoff changed')
        count += 3
    if mod == 'thehollow':
        whisper = output.split('Compiled from "WhispererDirector.java"',1)[1].split('Compiled from "',1)[0]
        audit.require('public final class com.spooftify.thehollow.director.WhispererDirector' in whisper and
                      'private static void fire(net.minecraft.class_3218, net.minecraft.class_3222, '
                      'com.spooftify.thehollow.config.HollowConfig, long, java.util.UUID);' in whisper, 'Whisper signature')
        audit.require(whisper.index('EventGate.ready:') < whisper.index('Method fire:')
                      < whisper.index('HollowSounds.playBehindYou:') < whisper.index('EventGate.note:'),
                      'Whisper sound and gate order changed')
        count += 2
    if mod == 'whiteenderman':
        hook = output.split('public static boolean onEntityJoinLevel(',1)[1].split('\n\n',1)[0]
        audit.require(hook.startswith('net.minecraft.class_1297, net.minecraft.class_1937, boolean);'), 'White signature')
        field = 'Field WHITE_ENDERMAN:Ljava/util/function/Supplier;'
        audit.require(hook.count(field) == 1 and
                      hook.index('WHITE_ENDERMAN_CHANCE:') < hook.index(field) < hook.index('method_5883:')
                      < hook.index('method_5647:') < hook.index('method_5651:') < hook.index('method_8649:'),
                      'White conversion hook no longer between the roll and allocation')
        audit.require('String white_enderman' in output, 'White registry name')
        count += 3
    if mod == 'mutantmonsters':
        for kind in ('creeper','enderman','skeleton','zombie'):
            audit.require('ModEntityTypes.MUTANT_' + kind.upper() + '_ENTITY_TYPE:' in output
                          and 'String mutant_' + kind in output, 'Mutant spawn list ' + kind)
            count += 1
    if mod == 'ancientbuilders':
        hook = output.split('public static void sendGuideLine(net.minecraft.class_3222);',1)[1].split('\n\n',1)[0]
        send = 'class_3222.method_43496:(Lnet/minecraft/class_2561;)V'
        audit.require(hook.count(send)==1 and hook.count('return')==1 and
                      re.search(re.escape(send) + r'\s+\d+: return\s*$', hook), 'Guide send no longer at sole return')
        count += 1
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


def verify_effects(archive):
    def body(path):
        return archive.read(f'data/watching/function/{path}.mcfunction').decode()
    root = 'events/block_detection/technical/placed_fire/'
    shrine = body(root+'found_shrine')
    audit.require('tag=fireTrace,sort=nearest,limit=1,distance=..6] add logged' in shrine
                  and 'tag @s add onShrine' in body(root+'log_marker')
                  and 'ftf.raycastLimit' in body(root+'complete_check')
                  and 'advancement revoke' in body('events/block_detection/placed_fire'), 'Shrine trace path changed')
    summons = [line for line in shrine.splitlines() if 'summon armor_stand' in line]
    audit.require(len(summons)==1 and all(f'"{tag}"' in summons[0] for tag in
                  ('shrine','herobrine','herobrineEntity','spread')), 'Direct shrine anchor changed')
    audit.require('as @a[' in next(line for line in body('main/20tick').splitlines()
                  if 'function watching:events/ghost_miner/start_mining' in line)
                  and 'schedule function watching:events/ghost_miner/start_mining' in
                  body('events/ghost_miner/continue_as_ghost_miner'), 'Miner sources changed')
    for group, roll, action in [('burning_base','try_burn','burn'), ('chilled_candles','try_douse','douse'),
                                ('crimson_curse','try_curse','curse'), ('torch_break','try_break','break'),
                                ('dreadful_donation','try_donate','donate')]:
        source = body(f'events/{group}/{roll}')
        audit.require('DayPassed 1' in source and f'function watching:events/{group}/{action}' in source
                      and body(f'events/{group}/{action}'), group+' trigger changed')
    for path in ['sounds/footsteps','door_open/create_door_ghost','relighting_shrine/relight']:
        audit.require(body('events/'+path), path)
    print('Verified Fog effect paths, shrine markers, daily rolls and miner continuation.')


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
                    verify_effects(archive)
                if mod in SYMBOLS:
                    checks += verify_symbols(jar, mod, archive)
    print(f'Passed {checks} bytecode and refmap checks.')

if __name__ == '__main__':
    main()
