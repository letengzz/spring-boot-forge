package io.github.letengzz.forge.service;

import io.github.letengzz.forge.common.ApiException;
import io.github.letengzz.forge.domain.CreateWidgetRequest;
import io.github.letengzz.forge.domain.Widget;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * In-memory demo service. Swap the map for a repository when adding a persistence module.
 */
@Service
public class WidgetService {

    private final ConcurrentMap<UUID, Widget> widgets = new ConcurrentHashMap<>();

    public Widget create(CreateWidgetRequest request) {
        Widget widget = Widget.create(request.name(), request.description());
        widgets.put(widget.id(), widget);
        return widget;
    }

    public @Nullable Widget find(UUID id) {
        return widgets.get(id);
    }

    public List<Widget> findAll() {
        return List.copyOf(widgets.values());
    }

    public Widget require(UUID id) {
        Widget widget = find(id);
        if (widget == null) {
            throw ApiException.notFound("Widget not found: " + id);
        }
        return widget;
    }
}
