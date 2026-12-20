package [=basePackage].application.admin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import [=basePackage].business.product.Product;
import [=basePackage].business.product.ProductService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@AutoConfigureMockMvc(addFilters = false)
@WebMvcTest(value = ProductController.class, properties = "forge.security.enabled=false")
class ProductControllerTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private ProductService service;

    @Test
    void defaultVersionReturnsSummary() {
        UUID id = UUID.randomUUID();
        given(service.require(id)).willReturn(new Product(id, "apple", "fruit", Instant.now()));

        assertThat(mvc.get().uri("/api/products/{id}", id))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.data.name")
                .isEqualTo("apple");
    }

    @Test
    void versionTwoReturnsFullRepresentation() {
        UUID id = UUID.randomUUID();
        given(service.require(id)).willReturn(new Product(id, "apple", "fruit", Instant.now()));

        assertThat(mvc.get().uri("/api/products/{id}", id).header("API-Version", "2"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.data.description")
                .isEqualTo("fruit");
    }
}
