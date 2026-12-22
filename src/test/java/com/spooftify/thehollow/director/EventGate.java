package com.spooftify.thehollow.director;

import java.util.UUID;

public final class EventGate {
    public static boolean ready(UUID player, long time) { return time > 0; }
    public static void note(UUID player, long time) {}
}
