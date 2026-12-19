package io.github.letengzz.forge.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import io.github.letengzz.forge.domain.Widget;
import io.github.letengzz.forge.service.WidgetService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@WebMvcTest(WidgetController.class)
class WidgetControllerTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private WidgetService service;

    @Test
    void defaultVersionReturnsSummary() {
        UUID id = UUID.randomUUID();
        given(service.require(id)).willReturn(new Widget(id, "apple", "fruit", Instant.now()));

        assertThat(mvc.get().uri("/api/widgets/{id}", id))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.data.name")
                .isEqualTo("apple");
    }

    @Test
    void versionTwoReturnsFullRepresentation() {
        UUID id = UUID.randomUUID();
        given(service.require(id)).willReturn(new Widget(id, "apple", "fruit", Instant.now()));

        assertThat(mvc.get().uri("/api/widgets/{id}", id).header("API-Version", "2"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.data.description")
                .isEqualTo("fruit");
    }
}
