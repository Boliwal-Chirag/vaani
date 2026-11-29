package com.vaani.ai;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class LlmService {

    private final GeminiClient geminiClient;
    private final ConcurrentHashMap<String, List<ConversationTurn>> conversationHistory = new ConcurrentHashMap<>();

    public LlmService(GeminiClient geminiClient) {
        this.geminiClient = geminiClient;
    }

    public LlmExtraction extract(String conversationId, String message, String taskContext, String businessId) {
        List<ConversationTurn> history = getHistory(conversationId);
        return geminiClient.extract(message, taskContext, history, businessId);
    }

    public List<ConversationTurn> getHistory(String conversationId) {
        if (conversationId == null) {
            return Collections.emptyList();
        }
        List<ConversationTurn> turns = conversationHistory.get(conversationId);
        if (turns == null) {
            return Collections.emptyList();
        }
        synchronized (turns) {
            return new ArrayList<>(turns);
        }
    }

    public void recordTurn(String conversationId, String role, String text) {
        if (conversationId == null || text == null || text.isBlank()) {
            return;
        }
        conversationHistory.compute(conversationId, (k, turns) -> {
            if (turns == null) {
                turns = Collections.synchronizedList(new ArrayList<>());
            }
            turns.add(new ConversationTurn(role, text));
            while (turns.size() > 10) {
                turns.remove(0);
            }
            return turns;
        });
    }

    public void clearHistory(String conversationId) {
        if (conversationId != null) {
            conversationHistory.remove(conversationId);
        }
    }

    public void clearAllHistory() {
        conversationHistory.clear();
    }
}
