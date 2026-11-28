package com.vaani.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaani.exception.LlmUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Service
public class VoiceTranscriptionService {

    private static final Logger log = LoggerFactory.getLogger(VoiceTranscriptionService.class);

    private static final String BASE_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent";

    private static final String PROMPT =
            "Transcribe this audio exactly as spoken. The speaker uses Hinglish (Hindi and English mixed) about a small shop: " +
            "customers, products, rupee amounts. Write Hindi words in Roman letters (for example 'paanch rice bag'). " +
            "Write numbers as digits. Output only the transcript, nothing else. If there is no speech, output an empty string.";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${app.llm.model}")
    private String model;

    public VoiceTranscriptionService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;

        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(15).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(15).toMillis());

        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .build();
    }

    /**
     * Transcribe audio bytes using Gemini generateContent API.
     *
     * @param audioBytes the raw bytes of the audio file
     * @param mimeType   the audio MIME type (e.g. audio/wav)
     * @return transcript string, or empty string if no speech
     */
    public String transcribe(byte[] audioBytes, String mimeType) {
        String base64Data = Base64.getEncoder().encodeToString(audioBytes);

        Map<String, Object> body = Map.of(
                "contents", List.of(
                        Map.of(
                                "parts", List.of(
                                        Map.of(
                                                "inline_data", Map.of(
                                                        "mime_type", mimeType,
                                                        "data", base64Data
                                                )
                                        ),
                                        Map.of(
                                                "text", PROMPT
                                        )
                                )
                        )
                ),
                "generationConfig", Map.of(
                        "temperature", 0
                )
        );

        return callWithRetry(body);
    }

    private String callWithRetry(Map<String, Object> body) {
        try {
            return doCall(body);
        } catch (LlmUnavailableException e) {
            log.warn("Voice transcription Gemini call failed, retrying once");
            try {
                return doCall(body);
            } catch (LlmUnavailableException retryEx) {
                throw retryEx;
            }
        }
    }

    private String doCall(Map<String, Object> body) {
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
                        log.error("Gemini voice transcription HTTP {} error: {}", resp.getStatusCode().value(), errorBody);
                        throw new LlmUnavailableException("Gemini returned HTTP " + resp.getStatusCode().value());
                    })
                    .body(String.class);
        } catch (LlmUnavailableException e) {
            throw e;
        } catch (RestClientResponseException e) {
            log.error("Gemini voice transcription HTTP {} error: {}", e.getStatusCode().value(), e.getResponseBodyAsString());
            throw new LlmUnavailableException("Gemini returned HTTP " + e.getStatusCode().value());
        } catch (Exception e) {
            log.error("Gemini voice transcription request failed: {}", e.getMessage());
            throw new LlmUnavailableException("Gemini request failed: " + e.getMessage());
        }

        return parseResponse(rawResponse);
    }

    private String parseResponse(String rawResponse) {
        try {
            JsonNode root = objectMapper.readTree(rawResponse);
            JsonNode textNode = root.at("/candidates/0/content/parts/0/text");
            if (textNode.isMissingNode() || textNode.isNull()) {
                return "";
            }
            String text = textNode.asText();
            if (text == null) {
                return "";
            }
            return text.strip();
        } catch (Exception e) {
            log.error("Failed to parse Gemini voice transcription response: {}", e.getMessage());
            throw new LlmUnavailableException("Failed to parse Gemini response: " + e.getMessage());
        }
    }
}
