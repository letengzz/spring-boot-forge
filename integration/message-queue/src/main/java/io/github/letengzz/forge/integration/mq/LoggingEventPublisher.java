package io.github.letengzz.forge.integration.mq;

import io.github.letengzz.forge.platform.api.DomainEvent;
import io.github.letengzz.forge.platform.api.EventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Default in-process adapter for the platform {@link EventPublisher} port so
 * the skeleton stays runnable with zero infrastructure. Replace with a broker
 * adapter by defining another bean.
 */
@Component
public class LoggingEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingEventPublisher.class);

    @Override
    public void publish(DomainEvent event) {
        log.info("domain event: type={} at={}", event.type(), event.occurredAt());
    }
}
