package com.vaani.controller;

import com.vaani.dto.CustomerDetailDto;
import com.vaani.dto.CustomerDto;
import com.vaani.dto.DashboardDto;
import com.vaani.dto.ProductDto;
import com.vaani.dto.SaleDto;
import com.vaani.dto.TaskDto;
import com.vaani.exception.GlobalExceptionHandler;
import com.vaani.exception.ValidationException;
import com.vaani.service.CustomerService;
import com.vaani.service.DashboardService;
import com.vaani.service.ProductService;
import com.vaani.service.SaleService;
import com.vaani.service.TaskService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        CustomerController.class,
        ProductController.class,
        SaleController.class,
        TaskController.class,
        DashboardController.class
})
@Import(GlobalExceptionHandler.class)
class ReadEndpointsTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomerService customerService;

    @MockitoBean
    private ProductService productService;

    @MockitoBean
    private SaleService saleService;

    @MockitoBean
    private TaskService taskService;

    @MockitoBean
    private DashboardService dashboardService;

    @Test
    void testGetCustomers() throws Exception {
        when(customerService.findAll()).thenReturn(List.of(
                new CustomerDto("cust-sunita", "Sunita", null, 1200),
                new CustomerDto("cust-rahul", "Rahul", null, 0)
        ));

        mockMvc.perform(get("/api/v1/customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("cust-sunita"))
                .andExpect(jsonPath("$[0].outstandingBalance").value(1200))
                .andExpect(jsonPath("$[1].id").value("cust-rahul"));
    }

    @Test
    void testGetCustomerById() throws Exception {
        when(customerService.findById("cust-sunita")).thenReturn(
                new CustomerDetailDto("cust-sunita", "Sunita", null, 1200, List.of())
        );

        mockMvc.perform(get("/api/v1/customers/cust-sunita"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("cust-sunita"))
                .andExpect(jsonPath("$.outstandingBalance").value(1200))
                .andExpect(jsonPath("$.ledger").isArray());
    }

    @Test
    void testGetProducts() throws Exception {
        when(productService.findAll()).thenReturn(List.of(
                new ProductDto("prod-rice", "Rice bag (25kg)", "bag", 500, 40, 10, false)
        ));

        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("prod-rice"))
                .andExpect(jsonPath("$[0].price").value(500))
                .andExpect(jsonPath("$[0].isLowStock").value(false));
    }

    @Test
    void testGetSales() throws Exception {
        when(saleService.findRecent()).thenReturn(List.of(
                new SaleDto("sale-1", "2026-11-28T09:00:00+05:30", "cust-rahul", "Rahul", List.of(), 2500, 1500, 1000)
        ));

        mockMvc.perform(get("/api/v1/sales"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("sale-1"))
                .andExpect(jsonPath("$[0].totalAmount").value(2500))
                .andExpect(jsonPath("$[0].paidAmount").value(1500))
                .andExpect(jsonPath("$[0].balanceAmount").value(1000));
    }

    @Test
    void testGetTasksAndDue() throws Exception {
        when(taskService.findByStatus("PENDING")).thenReturn(List.of(
                new TaskDto("task-1", "GENERAL", "Check stock", "2026-11-28T10:00:00+05:30", "PENDING", null, null, null)
        ));
        when(taskService.findDue()).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/tasks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("task-1"))
                .andExpect(jsonPath("$[0].status").value("PENDING"));

        mockMvc.perform(get("/api/v1/tasks/due"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void testCompleteTaskSuccess() throws Exception {
        when(taskService.complete("task-1")).thenReturn(
                new TaskDto("task-1", "GENERAL", "Check stock", "2026-11-28T10:00:00+05:30", "DONE", null, null, null)
        );

        mockMvc.perform(post("/api/v1/tasks/task-1/complete"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"));
    }

    @Test
    void testCompletePaymentFollowupRejection() throws Exception {
        when(taskService.complete("task-followup")).thenThrow(
                new ValidationException("PAYMENT_FOLLOWUP tasks can only be closed by confirming a payment")
        );

        mockMvc.perform(post("/api/v1/tasks/task-followup/complete"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.message").value("PAYMENT_FOLLOWUP tasks can only be closed by confirming a payment"));
    }

    @Test
    void testGetDashboard() throws Exception {
        when(dashboardService.getDashboard()).thenReturn(
                new DashboardDto(0, 0, 2450, List.of(), List.of(), 0)
        );

        mockMvc.perform(get("/api/v1/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOutstanding").value(2450));
    }
}
