package io.github.letengzz.forge.integration.mq;

import java.time.Instant;

/**
 * Marker contract for application events. Business layers publish these
 * without depending on a concrete broker.
 */
public interface DomainEvent {

    String type();

    Instant occurredAt();
}
