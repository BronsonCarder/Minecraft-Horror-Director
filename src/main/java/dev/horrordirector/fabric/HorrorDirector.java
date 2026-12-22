package dev.horrordirector.fabric;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.horrordirector.core.*;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class HorrorDirector implements ModInitializer {
    private static final System.Logger LOG = System.getLogger("HorrorDirector");
    private static final Map<MinecraftServer,Session> SESSIONS = new ConcurrentHashMap<>();

    private record Session(EncounterEngine engine, DirectorState save, boolean fog, boolean natural) {
        void sync() { if (save != null) save.update(engine.state()); }
    }

    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(HorrorDirector::start);
        ServerLifecycleEvents.SERVER_STOPPED.register(SESSIONS::remove);
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity.getType() != EntityType.ARMOR_STAND) return;
            Session s = SESSIONS.get(world.getServer());
            if (s != null && s.fog()) s.engine().armorStandLoaded(entity.getUuid(),entity.getCommandTags());
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            Session s = SESSIONS.get(server);
            if (s == null) return;
            s.engine().endTick(server.getOverworld().getTime(), id -> {
                for (ServerWorld world : server.getWorlds()) {
                    var entity = world.getEntity(id);
                    if (entity != null && entity.isAlive()) return true;
                }
                return false;
            });
            s.sync();
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
            dispatcher.register(literal("horrordirector").requires(source -> source.hasPermissionLevel(2))
                .then(literal("status").executes(ctx -> status(ctx.getSource())))
                .then(literal("gate").then(argument("name", StringArgumentType.word())
                    .then(literal("open").executes(ctx -> gate(ctx.getSource(), StringArgumentType.getString(ctx,"name"),true)))
                    .then(literal("close").executes(ctx -> gate(ctx.getSource(), StringArgumentType.getString(ctx,"name"),false)))))));
    }

    private static void start(MinecraftServer server) {
        var loader = FabricLoader.getInstance();
        var path = loader.getConfigDir().resolve("horrordirector.conf");
        if (Files.notExists(path)) return;
        Profile profile;
        try {
            profile = Profile.parse(Files.readAllLines(path));
        } catch (IOException | IllegalArgumentException ex) {
            LOG.log(System.Logger.Level.ERROR, "Invalid " + path + ". Scheduling disabled for this session.", ex);
            return;
        }
        if (profile.mode() == Schedule.Mode.OFF || profile.sources().isEmpty()) return;
        var sources = new HashMap<>(profile.sources());
        boolean fog = sources.containsKey(Profile.FOG);
        if (fog && !loader.getModContainer("watching").map(m ->
                m.getMetadata().getVersion().getFriendlyString().equals("1.9.4")).orElse(false)) {
            LOG.log(System.Logger.Level.WARNING, "From The Fog 1.9.4 missing or different. Skipping its rule.");
            sources.remove(Profile.FOG);
            fog = false;
        }
        sources.keySet().removeIf(id -> {
            if (!id.startsWith(Profile.NATURAL)) return false;
            var type = Identifier.tryParse(id.substring(Profile.NATURAL.length()));
            if (type != null && Registries.ENTITY_TYPE.containsId(type)) return false;
            LOG.log(System.Logger.Level.WARNING, "Missing entity for " + id + ". Skipping its rule.");
            return true;
        });
        boolean natural = sources.keySet().stream().anyMatch(id -> id.startsWith(Profile.NATURAL));
        if (!fog && !natural) return;
        var saved = profile.mode() == Schedule.Mode.ENFORCE
                ? server.getOverworld().getPersistentStateManager().getOrCreate(DirectorState.TYPE, "horrordirector")
                : null;
        var engine = new EncounterEngine(new Profile(profile.mode(), sources),
                saved == null ? Schedule.State.EMPTY : saved.snapshot());
        SESSIONS.put(server, new Session(engine, saved, fog, natural));
        LOG.log(System.Logger.Level.INFO, "Horror Director " + profile.mode() + ", Fog " + fog + ", natural " + natural);
    }

    public static boolean allowFunction(MinecraftServer server, Identifier id) {
        if (!id.getNamespace().equals("watching") || !id.getPath().startsWith("events/sightings/")) return true;
        Session s = SESSIONS.get(server);
        return s == null || !s.fog() || s.engine().function(id.getNamespace(), id.getPath(), server.getOverworld().getTime());
    }

    public static boolean allowNatural(ServerWorld world, MobEntity mob) {
        Session s = SESSIONS.get(world.getServer());
        return s == null || !s.natural() || s.engine().natural(Registries.ENTITY_TYPE.getId(mob.getType()).toString(),
                mob.getUuid(), world.getServer().getOverworld().getTime());
    }

    private static int status(ServerCommandSource source) {
        var server = source.getServer();
        Session s = SESSIONS.get(server);
        String text = s == null ? "Horror Director inactive. Check config and server log."
                : "Tick " + server.getOverworld().getTime() + " | Fog adapter " + s.fog() + " | " + s.engine().status();
        source.sendFeedback(() -> Text.literal(text),false);
        return 1;
    }

    private static int gate(ServerCommandSource source, String name, boolean open) {
        Session s = SESSIONS.get(source.getServer());
        if (s == null || !s.engine().gate(name, open)) {
            source.sendError(Text.literal("Unknown or inactive Horror Director gate " + name));
            return 0;
        }
        s.sync();
        source.sendFeedback(() -> Text.literal(name + (open ? " open" : " closed")), false);
        return 1;
    }
}
