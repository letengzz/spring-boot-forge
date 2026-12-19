package [=basePackage].application.mobile.web;

import [=basePackage].business.product.ProductService;
import [=basePackage].business.product.ProductSummary;
import [=basePackage].platform.api.ApiResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mobile-facing product endpoints. Deliberately compact: summaries only,
 * no create endpoint and no alternate API versions.
 */
@RestController
@RequestMapping("/api/m/products")
public class MobileProductController {

    private final ProductService service;

    public MobileProductController(ProductService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<ProductSummary>> list() {
        return ApiResponse.ok(service.findAll().stream().map(ProductSummary::from).toList());
    }

    @GetMapping("/{id}")
    public ApiResponse<ProductSummary> get(@PathVariable UUID id) {
        return ApiResponse.ok(ProductSummary.from(service.require(id)));
    }
}
