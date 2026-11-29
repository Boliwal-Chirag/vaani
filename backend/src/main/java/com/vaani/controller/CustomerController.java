package com.vaani.controller;

import com.vaani.dto.CustomerDetailDto;
import com.vaani.dto.CustomerDto;
import com.vaani.service.CustomerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customers")
@Tag(name = "Customers")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping
    @Operation(summary = "List all customers sorted by outstanding balance desc then name")
    public List<CustomerDto> list() {
        return customerService.findAll();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get customer detail with ledger (newest first)")
    public CustomerDetailDto get(@PathVariable String id) {
        return customerService.findById(id);
    }
}
