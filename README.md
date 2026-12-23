# Minecraft-Horror-Director

Coordinate horror encounters in a Fabric modpack. The scheduler grants or denies new attempts and lets the original mods run their own encounters.

**0.6.0-dev · Minecraft 1.21.1 · Fabric · Java 21**

The Ancient Builders example holds From The Fog sightings and selected effects until one player has received three recurring Guide sends. Survival Horror has no story prerequisite. Both examples start with rare Overworld horror storms and make them more frequent as the world ages. Both let a curator group encounters and set their recovery times. [Optional rules](examples/optional-rules.conf) cover Server-Side Horror visitors and scares, Claustrophobia, Echo Protocol, The Hollow, White Enderman conversions and four Mutant Monsters natural spawns. [Scope and timing](docs/native-events.md) explains which starts can be held and what releases each group.

This branch contains development work. [Pack validation](docs/validation.md) is still pending. The [Phase 0 investigation](docs/phase-0.md) lists other candidates and the risks of each integration.

## Try it

1. Use a disposable test instance with Fabric Loader 0.16.14 or newer and Fabric API for 1.21.1. Keep the higher minimum versions required by your other mods. Put the remapped Horror Director JAR in the mods folder on the integrated client or dedicated server.
2. Copy [Survival Horror](examples/survival-horror.conf) or [Ancient Builders](examples/ancient-builders.conf) to `config/horrordirector.conf`. These are independent example files. Copy individual optional blocks into the chosen file if desired. Both examples start in audit mode. If you already have a storm rule, edit it in place to avoid duplicate keys. No file means no scheduling.
3. Open a world with commands enabled and run `/horrordirector status`. Audit simulates decisions while letting the mods run. For the story example, use `/horrordirector guide get @s` to see your count. In a disposable world `/horrordirector guide set @s 3` simulates the example milestone.
4. Run `/horrordirector explain fog` to see what still needs to happen. Check `/horrordirector history rule fog` for recent decisions.
5. To enforce the rules, set `mode=enforce`, run `/horrordirector validate`, then `/horrordirector reload`. The audit session's test flags and counters are discarded.

[Curator tools](docs/curator-tools.md) · [Configuration and commands](docs/phase-1.md) · [Validation handoff](docs/validation.md)

### Build a recurring cast

A name that appears in a fake join message can turn up on a distant figure’s profile, then reappear in The Hollow’s impostor chat. [Shared names and weather pacing](docs/native-events.md) explains how to give those three sources one short list, preserve fixed names and preview the storm curve. Name sharing is off until you assign a pool to the relevant rules. [Introduce or retire individual names](docs/curator-tools.md) using world age, Guide progress and gates.

### Control what happens underground

For example, copy the `cave` block from the optional rules and add `cave.guideMessages=3` to Ancient Builders. Head and miner requests then wait for the same milestone as Fog. In Survival Horror, copy just the block to let either encounter happen first. The two configs stay independent.

Leave `cave.includeEffects=false` for server-only control. Set it to `true` to hold four Claustrophobia cues while the rule is blocked in enforce mode. This extra feature needs Horror Director on the client too. Vanilla audio and replacement soundpacks keep their existing behavior.

## Build and verify

From the repository root use Gradle 8.12.1 with JDK 21.

```sh
gradle --no-daemon --max-workers=2 check remapJar
```

The remapped JAR goes in `build/libs`. The Fabric build workflow also runs the checks and retains its ZIP for seven days. The separate [client audio experiment](probe/README.md) has its own build and is excluded from the scheduler JAR.

For offline checks use Python 3.11+ and JDK 21. No Gradle installation or Minecraft download is required for these commands.

```sh
python tools/check.py
python tools/check.py /path/to/the/eleven/reference/jars
python tools/audit.py /path/to/FromTheFog.jar --report graph.json
```

The first command runs the standalone scheduler and audio tests and parses metadata. The second also verifies the [reference build hashes](docs/builds.json), inspects Java symbols with javap and checks the Fog function graph and anchor tags. The third accepts individual JARs or directories and writes a new report. The scanner reads ZIP entries without executing the supplied mods. No third-party mod binaries, game files or audio are bundled.
