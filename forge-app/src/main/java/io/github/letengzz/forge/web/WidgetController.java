package io.github.letengzz.forge.web;

import io.github.letengzz.forge.common.ApiResponse;
import io.github.letengzz.forge.domain.CreateWidgetRequest;
import io.github.letengzz.forge.domain.Widget;
import io.github.letengzz.forge.domain.WidgetSummary;
import io.github.letengzz.forge.service.WidgetService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Demonstrates Spring Framework 7 API versioning: the same path serves two representations.
 */
@RestController
@RequestMapping("/api/widgets")
public class WidgetController {

    private final WidgetService service;

    public WidgetController(WidgetService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Widget>> create(@Valid @RequestBody CreateWidgetRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.create(request)));
    }

    @GetMapping
    public ApiResponse<List<Widget>> list() {
        return ApiResponse.ok(service.findAll());
    }

    @GetMapping(path = "/{id}", version = "1")
    public ApiResponse<WidgetSummary> getV1(@PathVariable UUID id) {
        return ApiResponse.ok(WidgetSummary.from(service.require(id)));
    }

    @GetMapping(path = "/{id}", version = "2")
    public ApiResponse<Widget> getV2(@PathVariable UUID id) {
        return ApiResponse.ok(service.require(id));
    }
}
