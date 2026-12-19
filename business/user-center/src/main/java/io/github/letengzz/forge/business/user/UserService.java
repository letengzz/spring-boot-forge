package io.github.letengzz.forge.business.user;

import io.github.letengzz.forge.platform.api.ApiException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * In-memory demo use case. Swap the map for a repository when persistence is selected.
 */
@Service
public class UserService {

    private final ConcurrentMap<UUID, User> users = new ConcurrentHashMap<>();

    public User create(CreateUserRequest request) {
        User user = User.create(request.username(), request.displayName());
        users.put(user.id(), user);
        return user;
    }

    public @Nullable User find(UUID id) {
        return users.get(id);
    }

    public List<User> findAll() {
        return List.copyOf(users.values());
    }

    public User require(UUID id) {
        User user = find(id);
        if (user == null) {
            throw ApiException.notFound("User not found: " + id);
        }
        return user;
    }
}
