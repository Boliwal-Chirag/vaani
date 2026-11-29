package com.vaani.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaani.dto.AssistantRequest;
import com.vaani.dto.AssistantResponse;
import com.vaani.dto.ProposedActionDto;
import com.vaani.dto.SaleProposalDto;
import com.vaani.dto.TaskProposalDto;
import com.vaani.service.AssistantService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AssistantController.class)
class AssistantControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AssistantService assistantService;

    @Test
    void testCommandsEndpointReturnsProposal() throws Exception {
        SaleProposalDto.CustomerRef customer = new SaleProposalDto.CustomerRef("cust-rahul", "Rahul", false);
        SaleProposalDto.ItemRef item = new SaleProposalDto.ItemRef("prod-rice", "Rice bag (25kg)", 5, 500, 2500);
        TaskProposalDto task1 = new TaskProposalDto("SUPPLIER_CALL", "Call supplier", "2026-11-29T09:00:00+05:30", null, null);
        TaskProposalDto task2 = new TaskProposalDto("PAYMENT_FOLLOWUP", "Collect ₹1,000 from Rahul", "2026-11-29T10:00:00+05:30", "cust-rahul", 1000);

        SaleProposalDto proposal = new SaleProposalDto(
                customer,
                List.of(item),
                2500,
                1500,
                "CASH",
                1000,
                List.of(task1, task2)
        );

        ProposedActionDto action = new ProposedActionDto(
                "act-456",
                "PENDING_CONFIRMATION",
                "RECORD_SALE",
                List.of(),
                proposal
        );

        AssistantResponse mockResponse = new AssistantResponse(
                "conv-1",
                "PROPOSAL",
                "Sold 5 rice bags to Rahul for ₹2,500, ₹1,500 paid. Confirm?",
                action
        );

        when(assistantService.processCommand(any(AssistantRequest.class))).thenReturn(mockResponse);

        AssistantRequest req = new AssistantRequest("conv-1", "Rahul ko paanch rice bag becha 2500 mein, 1500 cash diya, baaki kal dega. Kal subah supplier ko call yaad dilana", null);

        mockMvc.perform(post("/api/v1/assistant/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value("conv-1"))
                .andExpect(jsonPath("$.kind").value("PROPOSAL"))
                .andExpect(jsonPath("$.reply").value("Sold 5 rice bags to Rahul for ₹2,500, ₹1,500 paid. Confirm?"))
                .andExpect(jsonPath("$.action.actionId").value("act-456"))
                .andExpect(jsonPath("$.action.status").value("PENDING_CONFIRMATION"))
                .andExpect(jsonPath("$.action.intent").value("RECORD_SALE"))
                .andExpect(jsonPath("$.action.proposal.customer.id").value("cust-rahul"))
                .andExpect(jsonPath("$.action.proposal.customer.name").value("Rahul"))
                .andExpect(jsonPath("$.action.proposal.customer.isNew").value(false))
                .andExpect(jsonPath("$.action.proposal.items[0].productId").value("prod-rice"))
                .andExpect(jsonPath("$.action.proposal.items[0].productName").value("Rice bag (25kg)"))
                .andExpect(jsonPath("$.action.proposal.items[0].quantity").value(5))
                .andExpect(jsonPath("$.action.proposal.items[0].unitPrice").value(500))
                .andExpect(jsonPath("$.action.proposal.items[0].lineTotal").value(2500))
                .andExpect(jsonPath("$.action.proposal.totalAmount").value(2500))
                .andExpect(jsonPath("$.action.proposal.paidAmount").value(1500))
                .andExpect(jsonPath("$.action.proposal.paymentMethod").value("CASH"))
                .andExpect(jsonPath("$.action.proposal.balanceAmount").value(1000))
                .andExpect(jsonPath("$.action.proposal.tasks[0].type").value("SUPPLIER_CALL"))
                .andExpect(jsonPath("$.action.proposal.tasks[0].title").value("Call supplier"))
                .andExpect(jsonPath("$.action.proposal.tasks[0].customerId").doesNotExist())
                .andExpect(jsonPath("$.action.proposal.tasks[0].amount").doesNotExist())
                .andExpect(jsonPath("$.action.proposal.tasks[1].type").value("PAYMENT_FOLLOWUP"))
                .andExpect(jsonPath("$.action.proposal.tasks[1].title").value("Collect ₹1,000 from Rahul"))
                .andExpect(jsonPath("$.action.proposal.tasks[1].customerId").value("cust-rahul"))
                .andExpect(jsonPath("$.action.proposal.tasks[1].amount").value(1000));
    }
}
