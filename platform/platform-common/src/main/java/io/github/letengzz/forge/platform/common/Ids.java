package io.github.letengzz.forge.platform.common;

import java.util.UUID;

/**
 * Small, dependency-free identifier helpers shared across layers.
 */
public final class Ids {

    private Ids() {
    }

    public static UUID uuid() {
        return UUID.randomUUID();
    }

    public static String uuidText() {
        return uuid().toString();
    }
}
