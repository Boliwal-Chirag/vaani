package com.vaani.service;

import com.vaani.config.TenantContext;
import com.vaani.dto.ProductDto;
import com.vaani.dto.CreateProductRequest;
import com.vaani.entity.Business;
import com.vaani.entity.Product;
import com.vaani.repository.ProductRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepo;

    public ProductService(ProductRepository productRepo) {
        this.productRepo = productRepo;
    }

    @Transactional
    public ProductDto create(CreateProductRequest request) {
        Product product = new Product();
        product.setId("prod-" + UUID.randomUUID());
        Business business = new Business();
        business.setId(TenantContext.businessId());
        product.setBusiness(business);
        product.setName(request.name().trim());
        product.setUnit(request.unit().trim());
        product.setPrice(request.price());
        product.setCurrentStock(request.currentStock());
        product.setLowStockThreshold(request.lowStockThreshold());
        product.setAliases(request.aliases() == null ? "" : request.aliases().trim());
        return toDto(productRepo.save(product));
    }

    public List<ProductDto> findAll() {
        return productRepo.findAllByBusinessIdOrderByNameAsc(TenantContext.businessId())
                .stream()
                .map(this::toDto)
                .toList();
    }

    public ProductDto toDto(Product p) {
        return new ProductDto(
                p.getId(),
                p.getName(),
                p.getUnit(),
                p.getPrice(),
                p.getCurrentStock(),
                p.getLowStockThreshold(),
                p.getCurrentStock() < p.getLowStockThreshold()
        );
    }
}
