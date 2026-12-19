package io.github.letengzz.forge.integration.thirdparty;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * Registers the declarative client as a bean. No XML, no generated code.
 */
@Configuration(proxyBeanMethods = false)
public class ThirdPartyClientConfiguration {

    @Bean
    ThirdPartyClient thirdPartyClient(RestClient.Builder builder,
                                      @Value("${forge.third-party.base-url:https://api.example.com}") String baseUrl) {
        RestClient restClient = builder.baseUrl(baseUrl).build();
        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
                .build()
                .createClient(ThirdPartyClient.class);
    }

    @Bean
    RestClient.Builder thirdPartyRestClientBuilder() {
        return RestClient.builder();
    }
}
