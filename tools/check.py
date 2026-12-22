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
        'ImpostorDirector': ['public final class com.spooftify.thehollow.director.ImpostorDirector',
            'private static java.lang.String pickName(net.minecraft.class_3222, com.spooftify.thehollow.config.HollowConfig);',
            'Field com/spooftify/thehollow/config/HollowConfig.impostorUseOtherPlayerName:Z',
            'String multiplayer.player.joined', 'String multiplayer.player.left', 'String chat.type.text'],
        'EventGate': ['public final class com.spooftify.thehollow.director.EventGate',
                      'public static boolean ready(java.util.UUID, long);',
                      'public static void note(java.util.UUID, long);', 'eventGlobalGapTicks:'],
        **{name: ['EventGate.ready:', 'EventGate.note:'] for name in
           ['StarterDirector','PeekDirector','WhispererDirector','PeriodicSpawner']}
    },
    'whiteenderman': {'WhiteEnderman': ['onEntityJoinLevel(', 'WHITE_ENDERMAN_CHANCE:',
                                        'method_8649:']},
    'distantfriends': {
        'DistantFriend': ['checkFriendSpawn(', 'public class com.mrbysco.distantfriends.entity.DistantFriend',
            'method_5943(net.minecraft.class_5425, net.minecraft.class_1266, net.minecraft.class_3730, net.minecraft.class_1315);',
            'com/mrbysco/distantfriends/FriendNamesCache.nameList:Ljava/util/List;'],
        'FriendRegistry': ['String friend'],
        'PlayerData': ['public com.mrbysco.distantfriends.PlayerData(java.lang.String);',
                       'public java.lang.String name();', 'public java.lang.String texture();']},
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
    'serversidehorror': {
        'CommonClass': [
            'public class com.mars.serversidehorror.CommonClass',
            'public static void spawnFakePlayer(net.minecraft.class_3222, java.lang.String, int, boolean);',
            'public static boolean addFakeJoiner(net.minecraft.server.MinecraftServer, java.lang.String, boolean);',
            'public static boolean addFakeJoiner(net.minecraft.server.MinecraftServer, java.lang.String, java.lang.String);',
            'public static void particleJumpScare(net.minecraft.class_3222);',
            'public static void startFire(net.minecraft.class_3222, int);',
            'public static boolean playScarySound(net.minecraft.class_3222, int);',
            'public static boolean hitPlayerLightning(net.minecraft.class_3222);',
            'public static boolean placeSign(net.minecraft.class_3222, int, int);',
            'public static boolean placeHead(net.minecraft.class_3222, java.lang.String, int, int);',
            'fakeJoinerLeave(', 'TO_BE_JUMP_SCARED',
            *[f'public static void {name}(net.minecraft.class_3222, int, int);'
              for name in ('breakTorches','replaceTorches')],
            *[f'public static void {name}(net.minecraft.class_3222);' for name in ('fakeMining','fakeSteps')],
            *[f'public static java.util.Map<net.minecraft.class_3222, java.lang.Integer> {field};'
              for field in ('FAKE_PLAYERS','FAKE_JOINERS')],
            *[f'public static java.util.Map<net.minecraft.class_2338, net.minecraft.class_3222> {field};'
              for field in ('TORCHES_TO_BE_BROKEN', 'TORCHES_TO_BE_REPLACED',
                            'BLOCKS_TO_BE_MINED_FAKE', 'BLOCKS_TO_BE_STEPPED_ON_FAKE')]],
        'CommandRegistry': ['CommonClass.addFakeJoiner:(Lnet/minecraft/server/MinecraftServer;Ljava/lang/String;Z)Z'],
        'MinecraftServerMixin': ['ServersideHorrorConfig.random_fake_joiner_list:', 'CommonClass.removeFakePlayer:', 'CommonClass.fakeJoinerLeave:',
                                 'java/util/Iterator.remove:', 'java/util/Map.remove:'],
        'ServerPlayerMixin': ['CommonClass.hitPlayerLightning:', 'CommonClass.TO_BE_HIT_BY_LIGHTNING:']
    },
    'claustrophobia': {'PlayerMixin': ['RunStepSounds(', 'ClientPlayNetworking.send:',
                                       'SpawnMinerC2SPayload','SpawnHeadC2SPayload'],
                       'ModPackets': ['public class net.mysterouswafle.claustrophobia.packets.ModPackets',
                                      'public static void registerServer();'],
                       'ModEntities': ['String head_jumpscare', 'String miner_ghost'],
                       'CustomSounds': ['String ' + cue for cue in ('ambient','whispers','shhhh','behind_you','jumpscare')]},
    'mutantmonsters': {'BiomeModificationsHandler': ['registerMutantSpawn('],
                       'ModEntityTypes': ['String mutant_zombie'],
                       'SpawningPreventionHandler': ['onEntitySpawn(']},
    'echoesofantiquity': {'GravityAnchorSounds':['startHum('], 'VoidPedestalManager':['isSuppressed('],
                          'ModSounds': ['String gravity_anchor_active', 'String sifting'],
                          'ModEntities': ['String chorus_husk']}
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
    if mod == 'distantfriends':
        init = output.split('public net.minecraft.class_1315 method_5943(',1)[1].split('\n\n',1)[0]
        audit.require(init.count('FriendNamesCache.nameList:') == 1 and
                      init.index('FriendNamesCache.nameList:') < init.index('java/util/List.isEmpty:')
                      < init.index('java/util/List.get:') < init.index('PlayerData.name:')
                      < init.index('class_2631.method_52580:'), 'Friend name selection changed')
        count += 1
    if mod == 'serversidehorror':
        scripted = 'CommonClass.addFakeJoiner:(Lnet/minecraft/server/MinecraftServer;Ljava/lang/String;Ljava/lang/String;)Z'
        tick = output.split('Compiled from "MinecraftServerMixin.java"',1)[1].split('Compiled from "',1)[0]
        audit.require(output.count(scripted)==1 and tick.index('ServersideHorrorConfig.random_fake_joiner_list:')
                      < tick.index('java/lang/String.split:',tick.index('ServersideHorrorConfig.random_fake_joiner_list:'))
                      < tick.index(scripted), 'Scripted fake joiners no longer have an isolated overload')
        count += 1
        # TAIL is the final return only. Check queue writes and early exits separately.
        for method, field in [('spawnFakePlayer','FAKE_PLAYERS'), ('addFakeJoiner','FAKE_JOINERS'),
                              ('breakTorches','TORCHES_TO_BE_BROKEN'), ('replaceTorches','TORCHES_TO_BE_REPLACED'),
                              ('fakeMining','BLOCKS_TO_BE_MINED_FAKE'), ('fakeSteps','BLOCKS_TO_BE_STEPPED_ON_FAKE')]:
            paths = re.split(r'public static (?:void|boolean) ' + method + r'\(', output)[1:]
            audit.require(len(paths) == (2 if method == 'addFakeJoiner' else 1), method + ' overloads changed')
            for path in paths:
                path = path.split('\n\n',1)[0]
                insert = path.index('java/util/Map.put:', path.index('Field ' + field + ':'))
                audit.require('return' in path[:insert] and path[insert:].count('return') == 1,
                              method + ' no longer exits after queue insertion')
                count += 1
        strike = output.split('CommonClass.hitPlayerLightning:',1)[1].split('\n\n',1)[0]
        audit.require(strike.index('ifeq') < strike.index('CommonClass.TO_BE_HIT_BY_LIGHTNING:')
                      < strike.index('java/util/List.remove:'), 'Lightning retry contract changed')
        count += 1
    if mod == 'claustrophobia':
        for i, payload, entity in [(0, 'Head', 'HeadJumpscare'), (1, 'Miner', 'MinerGhostEntity')]:
            signature = (f'private static void lambda$registerServer${i}('
                         f'net.mysterouswafle.claustrophobia.packets.Spawn{payload}C2SPayload, '
                         'net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking$Context);')
            audit.require(signature in output, payload + ' handler changed')
            handler = output.split(signature,1)[1].split('\n\n',1)[0]
            spawn = 'class_1937.method_8649:(Lnet/minecraft/class_1297;)Z'
            audit.require(handler.count(spawn)==1 and handler.index('entity/custom/'+entity)
                          < handler.index(spawn) < handler.index('return'), payload + ' spawn changed')
            count += 2
        for field in ('AMBIENT_SOUND','WHISPERS','SHHHH','BEHIND_YOU'):
            audit.require('CustomSounds.' + field + ':' in output, field + ' missing from client path')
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
        # A zero timer must sample the dry provider (argument 2) without toggling rain.
        audit.require(re.search(r'Field rainTime:I\s+\d+: ifle +(\d+).*?\s\1: aload_0\s+\d+: aload_0\s+'
                                r'\d+: getfield +#\d+ +// Field raining:Z\s+\d+: ifeq +(\d+)\s+'
                                r'\d+: aload_3\s+\d+: goto +\d+\s+\2: aload_2\s+\d+: aload_1\s+'
                                r'\d+: invokevirtual +#\d+ +// Method net/minecraft/class_6017.method_35008:'
                                r'[^\n]+\s+\d+: putfield +#\d+ +// Field rainTime:I', weather, re.S),
                      'Weather dry resampling branch changed')
        for limits, field in [(r'ldc_w +#\d+ +// int 180000','RAIN_DELAY'),(r'sipush +24000','RAIN_DURATION')]:
            audit.require(re.search(r'sipush +12000\s+\d+: '+limits+r'\s+\d+: invokestatic +#\d+ +// Method '
                                    r'net/minecraft/class_6019.method_35017:[^\n]+\s+\d+: putstatic +#\d+ +// Field '
                                    +field+':',output), 'Preview timing changed for '+field)
        count += 5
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
        impostor = output.split('Compiled from "ImpostorDirector.java"',1)[1].split('Compiled from "',1)[0]
        pick = impostor.split('private static java.lang.String pickName(',1)[1].split('\n\n',1)[0]
        audit.require(pick.index('impostorName:') < pick.index('java/lang/String.isBlank:') < pick.index('areturn')
                      < pick.index('impostorUseOtherPlayerName:Z') < pick.index('GameProfile.getName:'),
                      'Fixed impostor name no longer has priority')
        field = 'ImpostorDirector$Impostor.name:Ljava/lang/String;'
        audit.require(impostor.count('Method pickName:')==1 and impostor.count(field)==5 and
                      impostor.index('Method pickName:') < impostor.index(field) < impostor.index('Method addToTabList:'),
                      'Impostor name lifetime changed')
        count += 2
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
        if sys.argv[1:2] == ['--weather']:
            if len(sys.argv)!=3:
                raise SystemExit('Usage: python tools/check.py --weather examples/ancient-builders.conf')
            run('java','-m','jdk.compiler/com.sun.tools.javac.Main','-d',tmp,
                *(ROOT/'src/main/java'/package).glob('*.java'), ROOT/'tools/WeatherPreview.java')
            subprocess.run(['java','-Xmx192m','-cp',tmp,'WeatherPreview',sys.argv[2]],check=True)
            return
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
