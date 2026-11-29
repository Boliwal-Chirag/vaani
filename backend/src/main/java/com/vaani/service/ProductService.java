package com.vaani.service;

import com.vaani.config.SeedConfig;
import com.vaani.dto.ProductDto;
import com.vaani.entity.Product;
import com.vaani.repository.ProductRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepo;

    public ProductService(ProductRepository productRepo) {
        this.productRepo = productRepo;
    }

    public List<ProductDto> findAll() {
        return productRepo.findAllByBusinessIdOrderByNameAsc(SeedConfig.BIZ_ID)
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
