package com.shaahil.resumeapi.ai.chat;

import java.util.List;

public class ReplyTemplates {

    private static final String EXAMPLES = " Examples: What have I built with Spring Boot? "
            + "Where am I based? What are my main skills?";

    private ReplyTemplates() {
    }

    public static String welcome() {
        return "Hi! I can answer questions about my experience, projects and skills." + EXAMPLES;
    }

    public static String fallback() {
        return "Sorry, I couldn't answer that just now. Please try again in a moment, "
                + "or ask me directly through the contact form.";
    }

    public static String dailyLimitReached() {
        return "I've answered a lot of questions today and need to pause for now. "
                + "Please try again tomorrow, or ask me directly through the contact form.";
    }

    /** Buttons offered after a welcome or a decline. Each one is answered well by the knowledge files. */
    public static List<String> starterQuestions() {
        return List.of("What have you built with Spring Boot?", "Where are you based?",
                "What are your main skills?");
    }

    public static String declineBelowFloor() {
        return "I only answer questions about my work and background." + EXAMPLES;
    }
}
