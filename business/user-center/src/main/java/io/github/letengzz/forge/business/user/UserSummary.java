package io.github.letengzz.forge.business.user;

import java.util.UUID;

/**
 * Compact user representation intended for list views.
 */
public record UserSummary(UUID id, String username) {

    public static UserSummary from(User user) {
        return new UserSummary(user.id(), user.username());
    }
}
