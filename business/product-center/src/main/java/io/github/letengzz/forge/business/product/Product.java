package io.github.letengzz.forge.business.product;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Product aggregate owned by the product center.
 */
public record Product(UUID id, String name, @Nullable String description, Instant createdAt) {

    public static Product create(String name, @Nullable String description) {
        return new Product(UUID.randomUUID(), name, description, Instant.now());
    }
}
