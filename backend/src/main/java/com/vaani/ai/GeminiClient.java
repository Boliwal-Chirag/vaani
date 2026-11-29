package com.vaani.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaani.config.ClockConfig;
import com.vaani.exception.LlmUnavailableException;
import com.vaani.repository.CustomerRepository;
import com.vaani.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class GeminiClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);

    private static final String BASE_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final java.time.Clock clock;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;

    @Value("${app.llm.model}")
    private String model;

    private final String systemPromptTemplate;

    public GeminiClient(@Qualifier("geminiRestClient") RestClient restClient,
                        ObjectMapper objectMapper,
                        java.time.Clock clock,
                        CustomerRepository customerRepository,
                        ProductRepository productRepository) throws IOException {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;

        var resource = new ClassPathResource("prompts/extraction-system.txt");
        this.systemPromptTemplate = resource.getContentAsString(StandardCharsets.UTF_8);
    }

    /**
     * Extract structured intent from a user message.
     *
     * @param message      the raw user message
     * @param taskContext  "none" or the text of the task the user is replying to
     * @param history      recent conversation turns (may be empty); each entry has role + text
     * @param businessId   used to fetch customer/product names for prompt context
     */
    public LlmExtraction extract(String message, String taskContext,
                                 List<ConversationTurn> history, String businessId) {
        String systemText = buildSystemPrompt(taskContext, businessId);
        Map<String, Object> body = buildRequestBody(systemText, history, message);

        return callWithRetry(body);
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private String buildSystemPrompt(String taskContext, String businessId) {
        String now = OffsetDateTime.now(clock)
                .atZoneSameInstant(ClockConfig.ZONE_KOLKATA)
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);

        List<String> customerNames = customerRepository.findAllNamesByBusinessId(businessId);
        List<String> productNames = productRepository.findAllNamesByBusinessId(businessId);

        return systemPromptTemplate
                .replace("{{NOW}}", now)
                .replace("{{CUSTOMERS}}", String.join(", ", customerNames))
                .replace("{{PRODUCTS}}", String.join(", ", productNames))
                .replace("{{TASK_CONTEXT}}", taskContext != null ? taskContext : "none");
    }

    private Map<String, Object> buildRequestBody(String systemText,
                                                 List<ConversationTurn> history,
                                                 String message) {
        // contents: history turns + new user message
        List<Map<String, Object>> contents = new ArrayList<>();
        for (ConversationTurn turn : history) {
            contents.add(Map.of(
                    "role", turn.role(),
                    "parts", List.of(Map.of("text", turn.text()))
            ));
        }
        contents.add(Map.of(
                "role", "user",
                "parts", List.of(Map.of("text", message))
        ));

        return Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", systemText))),
                "contents", contents,
                "generationConfig", Map.of(
                        "temperature", 0,
                        "responseMimeType", "application/json"
                )
        );
    }

    private LlmExtraction callWithRetry(Map<String, Object> body) {
        try {
            return doCall(body);
        } catch (LlmUnavailableException e) {
            log.warn("Gemini call failed, retrying once");
            try {
                return doCall(body);
            } catch (LlmUnavailableException retryEx) {
                throw retryEx;
            }
        }
    }

    private LlmExtraction doCall(Map<String, Object> body) {
        String apiKey = System.getenv("GEMINI_API_KEY");

        String rawResponse;
        try {
            rawResponse = restClient.post()
                    .uri(BASE_URL, model)
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .onStatus(status -> !status.is2xxSuccessful(), (req, resp) -> {
                        String errorBody;
                        try {
                            errorBody = new String(resp.getBody().readAllBytes(), StandardCharsets.UTF_8);
                        } catch (IOException ex) {
                            errorBody = "(unreadable)";
                        }
                        log.error("Gemini HTTP {} error: {}", resp.getStatusCode().value(), errorBody);
                        throw new LlmUnavailableException("Gemini returned HTTP " + resp.getStatusCode().value());
                    })
                    .body(String.class);
        } catch (LlmUnavailableException e) {
            throw e;
        } catch (RestClientResponseException e) {
            log.error("Gemini HTTP {} error: {}", e.getStatusCode().value(), e.getResponseBodyAsString());
            throw new LlmUnavailableException("Gemini returned HTTP " + e.getStatusCode().value());
        } catch (Exception e) {
            log.error("Gemini request failed: {}", e.getMessage());
            throw new LlmUnavailableException("Gemini request failed: " + e.getMessage());
        }

        return parseResponse(rawResponse);
    }

    private LlmExtraction parseResponse(String rawResponse) {
        try {
            JsonNode root = objectMapper.readTree(rawResponse);
            String text = root.at("/candidates/0/content/parts/0/text").asText();

            // Strip optional ``` fences
            text = text.strip();
            if (text.startsWith("```")) {
                int firstNewline = text.indexOf('\n');
                int lastFence = text.lastIndexOf("```");
                if (firstNewline != -1 && lastFence > firstNewline) {
                    text = text.substring(firstNewline + 1, lastFence).strip();
                }
            }

            return objectMapper.readValue(text, LlmExtraction.class);
        } catch (Exception e) {
            log.error("Failed to parse Gemini response: {}", e.getMessage());
            throw new LlmUnavailableException("Failed to parse Gemini response: " + e.getMessage());
        }
    }
}
