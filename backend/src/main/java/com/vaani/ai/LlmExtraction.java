package com.vaani.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.ArrayList;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class LlmExtraction {

    private String intent;
    private String customerName;
    private String productName;
    private List<LlmItem> items = new ArrayList<>();
    private Integer totalAmount;
    private Integer paidAmount;
    private String paymentMethod;
    private List<LlmTask> tasks = new ArrayList<>();

    // ── Getters & setters ────────────────────────────────────────────────────

    public String getIntent() { return intent; }
    public void setIntent(String intent) { this.intent = intent; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }

    public List<LlmItem> getItems() { return items; }
    public void setItems(List<LlmItem> items) { this.items = items != null ? items : new ArrayList<>(); }

    public Integer getTotalAmount() { return totalAmount; }
    public void setTotalAmount(Integer totalAmount) { this.totalAmount = totalAmount; }

    public Integer getPaidAmount() { return paidAmount; }
    public void setPaidAmount(Integer paidAmount) { this.paidAmount = paidAmount; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }

    public List<LlmTask> getTasks() { return tasks; }
    public void setTasks(List<LlmTask> tasks) { this.tasks = tasks != null ? tasks : new ArrayList<>(); }

    // ── Inner DTOs ───────────────────────────────────────────────────────────

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LlmItem {
        private String productName;
        private Double quantity;

        public String getProductName() { return productName; }
        public void setProductName(String productName) { this.productName = productName; }

        public Double getQuantity() { return quantity; }
        public void setQuantity(Double quantity) { this.quantity = quantity; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LlmTask {
        private String type;
        private String title;
        private String dueAt;

        public String getType() { return type; }
        public void setType(String type) { this.type = type; }

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }

        public String getDueAt() { return dueAt; }
        public void setDueAt(String dueAt) { this.dueAt = dueAt; }
    }
}
