package io.github.letengzz.forge.business.product;

import io.github.letengzz.forge.platform.api.ApiException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * In-memory demo use case, shared by both delivery applications.
 */
@Service
public class ProductService {

    private final ConcurrentMap<UUID, Product> products = new ConcurrentHashMap<>();

    public Product create(CreateProductRequest request) {
        Product product = Product.create(request.name(), request.description());
        products.put(product.id(), product);
        return product;
    }

    public @Nullable Product find(UUID id) {
        return products.get(id);
    }

    public List<Product> findAll() {
        return List.copyOf(products.values());
    }

    public Product require(UUID id) {
        Product product = find(id);
        if (product == null) {
            throw ApiException.notFound("Product not found: " + id);
        }
        return product;
    }
}
