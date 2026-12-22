# Minecraft-Horror-Director

Coordinate horror encounters in a Fabric modpack. The scheduler grants or denies new attempts and lets the original mods run their own encounters.

**0.1.0-alpha.1 · Minecraft 1.21.1 · Fabric · Java 21**

This development build covers four From The Fog 1.9.4 sightings and configurable natural mob spawns. The two examples pair From The Fog with Distant Friends. Other mods in the [Phase 0 investigation](docs/phase-0.md) still need individual testing.

## Try it

1. Use a disposable test instance with Fabric Loader 0.16.14 or newer and Fabric API for 1.21.1. Keep the higher minimum versions required by your other mods. Put the remapped Horror Director JAR in the mods folder on the integrated client or dedicated server.
2. Copy [Survival Horror](examples/survival-horror.conf) or [Ancient Builders](examples/ancient-builders.conf) to `config/horrordirector.conf`. These are independent example files. Both start in audit mode. No file means no scheduling.
3. Open a world with commands enabled and run `/horrordirector status`. Audit simulates decisions while letting the mods run. For the story example, use `/horrordirector gate guide_ready open` to simulate reaching the milestone.
4. To enforce the rules, set `mode=enforce` and reopen the world or restart the server. The audit session's test flags and counters are discarded.

[Configuration, commands, known limits and a short test plan](docs/phase-1.md)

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
