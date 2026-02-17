package com.pulsegrid.app;

public class PatientChatMessage {
    public enum Sender { PATIENT, AI, OFFLINE }

    private final Sender sender;
    private final String text;
    private final long timestampMs;
    private final String confidenceTag;

    public PatientChatMessage(Sender sender, String text, long timestampMs, String confidenceTag) {
        this.sender = sender;
        this.text = text;
        this.timestampMs = timestampMs;
        this.confidenceTag = confidenceTag;
    }

    public Sender getSender() { return sender; }
    public String getText() { return text; }
    public long getTimestampMs() { return timestampMs; }
    public String getConfidenceTag() { return confidenceTag; }
}
