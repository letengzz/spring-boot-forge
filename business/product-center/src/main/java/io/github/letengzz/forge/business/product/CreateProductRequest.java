package io.github.letengzz.forge.business.product;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Inbound DTO for creating a product.
 */
public record CreateProductRequest(
        @NotBlank String name,
        @Size(max = 120) @Nullable String description) {
}
