package io.github.letengzz.forge.business.user;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * User aggregate owned by the user center.
 */
public record User(UUID id, String username, @Nullable String displayName, Instant createdAt) {

    public static User create(String username, @Nullable String displayName) {
        return new User(UUID.randomUUID(), username, displayName, Instant.now());
    }
}
