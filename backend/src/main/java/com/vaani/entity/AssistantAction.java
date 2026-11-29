package com.vaani.entity;

import com.vaani.config.SeedConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;

@Entity
@Table(name = "assistant_actions")
public class AssistantAction {

    @Id
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "conversation_id", nullable = false)
    private String conversationId;

    @Column(name = "business_id", nullable = false)
    private String businessId = SeedConfig.BIZ_ID;

    @Column(name = "intent", nullable = false)
    private String intent;

    @Column(name = "proposal_json")
    private String proposalJson;

    @Column(name = "status", nullable = false)
    private String status = "PENDING_CONFIRMATION";

    @Column(name = "result_json")
    private String resultJson;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    public AssistantAction() {
    }

    public AssistantAction(String id, String conversationId, String intent, String proposalJson,
                           String status, String resultJson, OffsetDateTime createdAt) {
        this.id = id;
        this.conversationId = conversationId;
        this.intent = intent;
        this.proposalJson = proposalJson;
        this.status = status;
        this.resultJson = resultJson;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getConversationId() {
        return conversationId;
    }

    public String getBusinessId() { return businessId; }
    public void setBusinessId(String businessId) { this.businessId = businessId; }

    public void setConversationId(String conversationId) {
        this.conversationId = conversationId;
    }

    public String getIntent() {
        return intent;
    }

    public void setIntent(String intent) {
        this.intent = intent;
    }

    public String getProposalJson() {
        return proposalJson;
    }

    public void setProposalJson(String proposalJson) {
        this.proposalJson = proposalJson;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getResultJson() {
        return resultJson;
    }

    public void setResultJson(String resultJson) {
        this.resultJson = resultJson;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
