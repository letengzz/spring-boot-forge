package io.github.letengzz.forge.platform.api;

/**
 * Outbound port for publishing domain events. Business code depends on this
 * platform contract; integration modules provide broker adapters.
 */
public interface EventPublisher {

    void publish(DomainEvent event);
}
