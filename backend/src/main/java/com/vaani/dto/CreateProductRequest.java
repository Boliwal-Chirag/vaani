package com.vaani.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateProductRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 40) String unit,
        @Min(0) int price,
        @Min(0) int currentStock,
        @Min(0) int lowStockThreshold,
        @Size(max = 300) String aliases
) {}
