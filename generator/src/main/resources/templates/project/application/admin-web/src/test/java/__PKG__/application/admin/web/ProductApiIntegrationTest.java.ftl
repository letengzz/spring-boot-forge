package [=basePackage].application.admin.web;

import static org.assertj.core.api.Assertions.assertThat;

import [=basePackage].business.product.CreateProductRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "forge.security.enabled=false")
@AutoConfigureRestTestClient
class ProductApiIntegrationTest {

    @Autowired
    private RestTestClient client;

    @Test
    void createThenList() {
        client.post().uri("/api/products")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CreateProductRequest("apple", "fruit"))
                .exchange()
                .expectStatus().isCreated();

        client.get().uri("/api/products")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("apple"));
    }

    @Test
    void invalidPayloadReturnsBadRequest() {
        client.post().uri("/api/products")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CreateProductRequest("", null))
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

    @Test
    void frameworkErrorsKeepHttpSemantics() {
        client.get().uri("/api/does-not-exist")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("\"code\":404"));

        client.get().uri("/api/products/not-a-uuid")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("\"code\":400"));

        client.delete().uri("/api/products")
                .exchange()
                .expectStatus().isEqualTo(405)
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("\"code\":405"));
    }
}
