# Minecraft-Horror-Director
An intelligent system for managing multiple horror entity mods in a modpack.

## Phase 0 · Fabric 1.21.1 · Java 21

Research and experimental source. No released scheduler yet.

* [Compatibility findings](docs/phase-0.md) cover eleven builds, encounter starts, cleanup and the Guide.
* [Audio experiment](probe/README.md) explores switching between direct OGG replacements and the next available sound. It is isolated from the planned server scheduler.
* [Reference inventory](docs/builds.json) pins the exact inputs. No game files, third-party mods or audio are bundled.

Survival Horror and Ancient Builders use independent curator configurations. They share implementation and compatibility knowledge. Neither inherits rules from the other.

### Run the checks

Use Python 3.11+ and JDK 21. From the repository root, run any of the following.

```sh
python tools/check.py
python tools/check.py /path/to/the/eleven/reference/jars
python tools/audit.py /path/to/FromTheFog.jar --report graph.json
```

The first command tests the Java routing logic and parses the probe metadata offline. The second also checks all reference hashes, inspects Java symbols with javap, and verifies the From The Fog function graph. The third accepts any subset of JARs or folders. It writes a new JSON inventory and, when From The Fog is present, a graph with file-relative line numbers. Names in the graph are identifiers. Command text and audio stay local.

The scanner reads ZIP entries directly. It never runs the supplied mods. A changed reference build exits with an error so its integration can be reviewed. Additional mod IDs are labeled unreviewed. Avoid scanning a folder with multiple copies of the same mod.
