package io.github.letengzz.forge.business.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Inbound DTO for creating a user.
 */
public record CreateUserRequest(
        @NotBlank String username,
        @Size(max = 120) @Nullable String displayName) {
}
