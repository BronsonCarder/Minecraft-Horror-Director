# Audio probe for direct replacements

This experiment asks whether the same event can sound ordinary in one scene and distorted in another. It targets **Minecraft 1.21.1 Fabric clients**. It has no dependency on the horror mods and makes no server changes.

## How it works

When Minecraft prepares the audio resources, collect the winning pack IDs for `minecraft:sounds/*.ogg`, including nested paths. Only consider files whose winning resource is supplied by one of two explicitly configured packs. Find the nearest underlying sound outside those packs and make it available under a separate internal key. Keep the original path and resource intact. Route each new static sample or stream request before cache lookup.

A higher-priority unrelated pack wins. A missing alternative, alias collision or mismatched stack keeps the original sound. If both managed packs replace one path, each can be heard separately where a baseline exists. A track that already started finishes normally. This prototype doesn't seek, crossfade, reschedule music or modify the volume mixer. A loop may need to restart before it changes.

This is file-level routing. If a mod deliberately plays a vanilla sample, that sample follows the same rule. Test story music and any other authored uses of vanilla paths. This approach does not cover separate music players, new event definitions, custom sound banks or changes to the weighted contents of sounds.json.

## Try it in an isolated client

1. Build with Java 21 and Gradle 8.12 from this directory using `gradle clean check remapJar`. Use the remapped JAR from `build/libs` in a disposable 1.21.1 Fabric instance with Fabric API. Use loader and API versions satisfying the whole pack. No server installation is required.
2. Enable the two regular replacement packs in their intended priority order. On the first launch routing is inactive. Find **Winning Minecraft OGGs by pack ID** in the client log. Copy the exact IDs into `config/horrordirector-audio.properties`. The following IDs are examples.

   ```properties
   musicPack=file/Analog Horror Music.zip
   ambiancePack=file/Analog Horror Ambiance.zip
   ```

3. Reload resources once with F3+T after editing the file. In a world, run `/hdaudio`. Check that the switchable count is positive. A zero count can indicate a mismatched ID, a pack with higher priority, or missing underlying resources.
4. Use the local commands below. The setting lasts for this client session. Switching modes requires no pack reload. The night window is only a test input.

| Command | New playback requests |
| --- | --- |
| `/hdaudio both` | Normal pack order, the startup default |
| `/hdaudio base` | Skip both selected packs where an alternative exists |
| `/hdaudio ambiance` | Allow only the selected ambiance pack of the two |
| `/hdaudio music` | Allow only the selected music pack of the two |
| `/hdaudio night` | Both from tick 13000 to 22999 of each day, base otherwise |

## Runtime checks still needed

* In a test world, compare a known replaced short sound in base → both → base. Repeat with a streamed music track, stopping only the test track between trials. Check that the first sound cached does not stick in later modes.
* Check a single-pack install, no configuration, both packs, missing entries, higher-priority overrides, resource reload and reconnect. Listen for unintended changes in levels, pitch, subtitles and spatial positioning.
* Exercise The Hollow's own ducking and Ancient Builders' authored music. Confirm no double attenuation or restarted music. Confirm that removing the probe restores ordinary pack behavior.
* Inspect the remapped mixin targets and client log before treating the probe as compatible. No production mod depends on these experimental hooks.

The standalone test exercises simulated pack stacks including overlaps, missing fallbacks, collisions, repeated toggles and night boundaries. It does not launch Minecraft. The reference JAR set does not include the two soundpack ZIPs.

### Mapping references

* [ResourceManager.getAllResources](https://maven.fabricmc.net/docs/yarn-1.21.1%2Bbuild.1/net/minecraft/resource/ResourceManager.html) lists layers in ascending priority.
* [Resource.getPackId](https://maven.fabricmc.net/docs/yarn-1.21.1%2Bbuild.3/net/minecraft/resource/Resource.html) identifies the loaded pack.
* [SoundManager.SoundList](https://maven.fabricmc.net/docs/yarn-1.21.1%2Bbuild.3/net/minecraft/client/sound/SoundManager.SoundList.html) and [SoundLoader](https://maven.fabricmc.net/docs/yarn-1.21.1%2Bbuild.3/net/minecraft/client/sound/SoundLoader.html) are the proposed client interception points.
