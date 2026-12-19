package io.github.letengzz.forge.integration.mq;

/**
 * Outbound port for publishing domain events.
 */
public interface EventPublisher {

    void publish(DomainEvent event);
}
