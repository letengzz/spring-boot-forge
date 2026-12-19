package [=basePackage].application.admin.web;

import [=basePackage].business.product.CreateProductRequest;
import [=basePackage].business.product.Product;
import [=basePackage].business.product.ProductService;
import [=basePackage].business.product.ProductSummary;
import [=basePackage].platform.api.ApiResponse;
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
 * Demonstrates Spring Framework 7 API versioning: one path, two representations.
 */
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Product>> create(@Valid @RequestBody CreateProductRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.create(request)));
    }

    @GetMapping
    public ApiResponse<List<Product>> list() {
        return ApiResponse.ok(service.findAll());
    }

    @GetMapping(path = "/{id}", version = "1")
    public ApiResponse<ProductSummary> getV1(@PathVariable UUID id) {
        return ApiResponse.ok(ProductSummary.from(service.require(id)));
    }

    @GetMapping(path = "/{id}", version = "2")
    public ApiResponse<Product> getV2(@PathVariable UUID id) {
        return ApiResponse.ok(service.require(id));
    }
}
