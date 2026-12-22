package dev.horrordirector.audio;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;
import static dev.horrordirector.audio.Routes.Mode;

public final class Probe implements ClientModInitializer {
    private static final System.Logger LOG = System.getLogger("HorrorDirector.Audio");
    private static volatile Routes<Identifier> current = Routes.empty();
    private static volatile Mode active = Mode.BOTH;
    private static Mode requested = Mode.BOTH;

    @Override public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            active = client.world == null ? Mode.BOTH : requested.at(client.world.getTimeOfDay());
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
            var root = literal("hdaudio").executes(ctx -> {
                ctx.getSource().sendFeedback(Text.literal("Audio " + requested + " (now " + active
                        + "), switchable " + current.size() + ", skipped " + current.missing()
                        + ". See the client log for pack IDs."));
                return 1;
            });
            for (Mode mode : Mode.values()) {
                root.then(literal(mode.name().toLowerCase(Locale.ROOT)).executes(ctx -> {
                    requested = mode;
                    ctx.getSource().sendFeedback(Text.literal("Audio mode " + mode + " for new sounds"));
                    return 1;
                }));
            }
            dispatcher.register(root);
        });
    }

    public static Routes<Identifier> prepare(Map<Identifier, Resource> files, ResourceManager manager) {
        var counts = new TreeMap<String,Integer>();
        files.forEach((id, file) -> {
            if (supported(id)) counts.merge(file.getPackId(), 1, Integer::sum);
        });
        LOG.log(System.Logger.Level.INFO, "Winning Minecraft OGGs by pack ID " + counts);
        var path = FabricLoader.getInstance().getConfigDir().resolve("horrordirector-audio.properties");
        if (!Files.isRegularFile(path)) return Routes.empty();
        try (var reader = Files.newBufferedReader(path)) {
            Properties config = new Properties();
            config.load(reader);
            return Routes.index(files, Probe::supported, manager::getAllResources, Resource::getPackId,
                    config.getProperty("musicPack", "").strip(), config.getProperty("ambiancePack", "").strip(),
                    (id, index) -> Identifier.of("horrordirector_audio_probe", "sounds/" + index + "/" + id.getPath()));
        } catch (IOException | RuntimeException ex) {
            LOG.log(System.Logger.Level.WARNING, "Keeping normal sound resolution", ex);
            return Routes.empty();
        }
    }

    private static boolean supported(Identifier id) {
        return id.getNamespace().equals("minecraft") && id.getPath().startsWith("sounds/")
                && id.getPath().endsWith(".ogg");
    }

    public static void reset() { current = Routes.empty(); }

    public static void publish(Routes<Identifier> routes) {
        current = routes;
        LOG.log(System.Logger.Level.INFO, "Switchable " + routes.size() + ", skipped " + routes.missing());
    }

    public static Identifier route(Identifier id) { return current.select(id, active); }
}
