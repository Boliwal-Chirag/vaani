package com.vaani.controller;

import com.vaani.ai.VoiceTranscriptionService;
import com.vaani.exception.LlmUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(VoiceController.class)
class VoiceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private VoiceTranscriptionService voiceService;

    @Test
    void transcribe_validWav_returnsTranscript() throws Exception {
        byte[] dummyAudio = new byte[]{1, 2, 3, 4};
        MockMultipartFile audioFile = new MockMultipartFile(
                "audio", "test.wav", "audio/wav", dummyAudio);

        when(voiceService.transcribe(any(), eq("audio/wav")))
                .thenReturn("Rahul ko paanch rice bag becha 2500 mein");

        mockMvc.perform(multipart("/api/v1/voice/transcriptions").file(audioFile))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transcript").value("Rahul ko paanch rice bag becha 2500 mein"));
    }

    @Test
    void transcribe_noSpeech_returnsEmptyTranscript() throws Exception {
        MockMultipartFile audioFile = new MockMultipartFile(
                "audio", "silent.wav", "audio/wav", new byte[]{1, 2});

        when(voiceService.transcribe(any(), eq("audio/wav")))
                .thenReturn("");

        mockMvc.perform(multipart("/api/v1/voice/transcriptions").file(audioFile))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transcript").value(""));
    }

    @Test
    void transcribe_validMpeg_returnsTranscript() throws Exception {
        MockMultipartFile audioFile = new MockMultipartFile(
                "audio", "test.mp3", "audio/mpeg", new byte[]{1, 2});

        when(voiceService.transcribe(any(), eq("audio/mpeg")))
                .thenReturn("audio mpeg test");

        mockMvc.perform(multipart("/api/v1/voice/transcriptions").file(audioFile))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transcript").value("audio mpeg test"));
    }

    @Test
    void transcribe_missingAudioFile_returns400ValidationError() throws Exception {
        mockMvc.perform(multipart("/api/v1/voice/transcriptions"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    void transcribe_unsupportedMimeTypeWebm_returns400ValidationError() throws Exception {
        MockMultipartFile audioFile = new MockMultipartFile(
                "audio", "test.webm", "audio/webm", new byte[]{1, 2});

        mockMvc.perform(multipart("/api/v1/voice/transcriptions").file(audioFile))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    void transcribe_unsupportedMimeTypeMp4_returns400ValidationError() throws Exception {
        MockMultipartFile audioFile = new MockMultipartFile(
                "audio", "test.mp4", "audio/mp4", new byte[]{1, 2});

        mockMvc.perform(multipart("/api/v1/voice/transcriptions").file(audioFile))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    void transcribe_fileExceeds5Mb_returns400ValidationError() throws Exception {
        byte[] largeBytes = new byte[5 * 1024 * 1024 + 1];
        MockMultipartFile audioFile = new MockMultipartFile(
                "audio", "large.wav", "audio/wav", largeBytes);

        mockMvc.perform(multipart("/api/v1/voice/transcriptions").file(audioFile))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    void transcribe_geminiFails_returns502LlmUnavailable() throws Exception {
        MockMultipartFile audioFile = new MockMultipartFile(
                "audio", "test.wav", "audio/wav", new byte[]{1, 2});

        when(voiceService.transcribe(any(), eq("audio/wav")))
                .thenThrow(new LlmUnavailableException("Gemini returned HTTP 503"));

        mockMvc.perform(multipart("/api/v1/voice/transcriptions").file(audioFile))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("LLM_UNAVAILABLE"));
    }
}
