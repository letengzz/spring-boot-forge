package io.github.letengzz.forge.domain;

import java.util.UUID;

/**
 * API version 1 representation: intentionally smaller than {@link Widget}.
 */
public record WidgetSummary(UUID id, String name) {

    public static WidgetSummary from(Widget widget) {
        return new WidgetSummary(widget.id(), widget.name());
    }
}
