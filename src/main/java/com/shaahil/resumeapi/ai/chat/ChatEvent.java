package com.shaahil.resumeapi.ai.chat;

import java.util.List;
import java.util.stream.Collectors;

public record ChatEvent(String type, String data) {

    public static ChatEvent token(String data) {
        return new ChatEvent("token", data);
    }

    public static ChatEvent citations(String data) {
        return new ChatEvent("citations", data);
    }

    /** The data is a JSON array of question strings, for example ["What did you build?","Where are you based?"]. */
    public static ChatEvent suggestions(List<String> questions) {
        String json = questions.stream()
                .map(question -> "\"" + question.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
                .collect(Collectors.joining(",", "[", "]"));
        return new ChatEvent("suggestions", json);
    }

    public static ChatEvent done() {
        return new ChatEvent("done", "");
    }
}
