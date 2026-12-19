package io.github.letengzz.forge.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.letengzz.forge.domain.CreateWidgetRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class WidgetApiIntegrationTest {

    @Autowired
    private RestTestClient client;

    @Test
    void createThenList() {
        client.post().uri("/api/widgets")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CreateWidgetRequest("apple", "fruit"))
                .exchange()
                .expectStatus().isCreated();

        client.get().uri("/api/widgets")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("apple"));
    }

    @Test
    void invalidPayloadReturnsBadRequest() {
        client.post().uri("/api/widgets")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CreateWidgetRequest("", null))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("\"code\":400"));
    }

    @Test
    void requestsRunOnVirtualThreads() {
        client.get().uri("/api/system/thread")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("VirtualThread"));
    }
}
