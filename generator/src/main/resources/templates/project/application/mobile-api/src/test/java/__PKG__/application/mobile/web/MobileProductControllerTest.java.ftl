package [=basePackage].application.mobile.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import [=basePackage].business.product.Product;
import [=basePackage].business.product.ProductService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@AutoConfigureMockMvc(addFilters = false)
@WebMvcTest(value = MobileProductController.class, properties = "forge.security.enabled=false")
class MobileProductControllerTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private ProductService service;

    @Test
    void listReturnsSummariesOnly() {
        UUID id = UUID.randomUUID();
        given(service.findAll()).willReturn(List.of(new Product(id, "apple", "fruit", Instant.now())));

        assertThat(mvc.get().uri("/api/m/products"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.data[0].id")
                .isEqualTo(id.toString());
        assertThat(mvc.get().uri("/api/m/products"))
                .bodyJson()
                .extractingPath("$.data[0].name")
                .isEqualTo("apple");
    }

    @Test
    void getReturnsSummary() {
        UUID id = UUID.randomUUID();
        given(service.require(id)).willReturn(new Product(id, "apple", "fruit", Instant.now()));

        assertThat(mvc.get().uri("/api/m/products/{id}", id))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.data.name")
                .isEqualTo("apple");
        assertThat(mvc.get().uri("/api/m/products/{id}", id))
                .bodyJson()
                .doesNotHavePath("$.data.description");
    }
}
