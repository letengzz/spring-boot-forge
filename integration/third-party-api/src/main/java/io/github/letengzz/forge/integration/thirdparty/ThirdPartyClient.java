package io.github.letengzz.forge.integration.thirdparty;

import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/**
 * Declarative HTTP client contract using Spring Framework 7's HTTP Service Client.
 * Point {@code baseUrl} at a real provider and replace the sample path as needed.
 */
@HttpExchange(url = "${forge.third-party.base-url:https://api.example.com}", accept = "application/json")
public interface ThirdPartyClient {

    @GetExchange("/health")
    String health();
}
