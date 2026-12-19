package io.github.letengzz.forge.business.product;

import java.util.UUID;

/**
 * API version 1 representation: intentionally smaller than {@link Product}.
 */
public record ProductSummary(UUID id, String name) {

    public static ProductSummary from(Product product) {
        return new ProductSummary(product.id(), product.name());
    }
}
