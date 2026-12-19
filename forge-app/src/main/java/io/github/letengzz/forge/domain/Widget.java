package io.github.letengzz.forge.domain;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Example aggregate used to demonstrate the skeleton's conventions.
 */
public record Widget(UUID id, String name, @Nullable String description, Instant createdAt) {

    public static Widget create(String name, @Nullable String description) {
        return new Widget(UUID.randomUUID(), name, description, Instant.now());
    }
}
