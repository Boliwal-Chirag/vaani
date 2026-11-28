package com.vaani.ai;

/**
 * A single turn in a conversation with the LLM.
 *
 * @param role "user" or "model"
 * @param text the text content of the turn
 */
public record ConversationTurn(String role, String text) {}
