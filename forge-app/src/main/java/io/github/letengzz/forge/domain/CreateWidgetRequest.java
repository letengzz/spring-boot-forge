package io.github.letengzz.forge.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Inbound DTO with Jakarta Validation (Bean Validation 3.1).
 */
public record CreateWidgetRequest(
        @NotBlank String name,
        @Size(max = 120) @Nullable String description) {
}
