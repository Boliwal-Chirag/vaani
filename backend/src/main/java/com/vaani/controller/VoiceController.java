package com.vaani.controller;

import com.vaani.ai.VoiceTranscriptionService;
import com.vaani.exception.ValidationException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/voice")
@Tag(name = "Voice", description = "Voice transcription operations")
public class VoiceController {

    private static final long MAX_FILE_SIZE = 5 * 1024 * 1024; // 5 MB

    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "audio/wav",
            "audio/mpeg",
            "audio/ogg",
            "audio/flac",
            "audio/aac",
            "audio/aiff"
    );

    private static final Map<String, String> MIME_SYNONYMS = Map.of(
            "audio/x-wav", "audio/wav",
            "audio/wave", "audio/wav",
            "audio/mp3", "audio/mpeg",
            "audio/x-flac", "audio/flac",
            "audio/x-aiff", "audio/aiff"
    );

    private final VoiceTranscriptionService voiceService;

    public VoiceController(VoiceTranscriptionService voiceService) {
        this.voiceService = voiceService;
    }

    @PostMapping(value = "/transcriptions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Transcribe audio speech to text")
    public VoiceTranscriptionResponse transcribe(@RequestParam(value = "audio", required = false) MultipartFile audio) {
        if (audio == null || audio.isEmpty()) {
            throw new ValidationException("Audio file is required in 'audio' field");
        }

        if (audio.getSize() > MAX_FILE_SIZE) {
            throw new ValidationException("Audio file exceeds maximum upload size of 5 MB");
        }

        String rawContentType = audio.getContentType();
        String mimeType = (rawContentType != null && !rawContentType.isBlank())
                ? rawContentType.split(";")[0].trim().toLowerCase()
                : "";

        // Normalize synonyms
        mimeType = MIME_SYNONYMS.getOrDefault(mimeType, mimeType);

        // Fallback to filename extension if content-type was generic or absent
        if (("application/octet-stream".equals(mimeType) || mimeType.isBlank()) && audio.getOriginalFilename() != null) {
            String lowerName = audio.getOriginalFilename().toLowerCase();
            if (lowerName.endsWith(".wav")) mimeType = "audio/wav";
            else if (lowerName.endsWith(".mp3")) mimeType = "audio/mpeg";
            else if (lowerName.endsWith(".ogg")) mimeType = "audio/ogg";
            else if (lowerName.endsWith(".flac")) mimeType = "audio/flac";
            else if (lowerName.endsWith(".aac")) mimeType = "audio/aac";
            else if (lowerName.endsWith(".aiff") || lowerName.endsWith(".aif")) mimeType = "audio/aiff";
        }

        if (!ALLOWED_MIME_TYPES.contains(mimeType)) {
            throw new ValidationException("Unsupported audio format: " + rawContentType +
                    ". Supported formats: audio/wav, audio/mpeg, audio/ogg, audio/flac, audio/aac, audio/aiff");
        }

        byte[] bytes;
        try {
            bytes = audio.getBytes();
        } catch (IOException e) {
            throw new ValidationException("Unable to read audio file bytes: " + e.getMessage());
        }

        String transcript = voiceService.transcribe(bytes, mimeType);
        return new VoiceTranscriptionResponse(transcript != null ? transcript : "");
    }

    public record VoiceTranscriptionResponse(String transcript) {}
}
