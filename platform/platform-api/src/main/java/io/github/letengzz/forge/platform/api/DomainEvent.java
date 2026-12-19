package io.github.letengzz.forge.platform.api;

import java.time.Instant;

/**
 * Marker contract for application events. Business layers publish these
 * without depending on a concrete broker or integration module.
 */
public interface DomainEvent {

    String type();

    Instant occurredAt();
}
