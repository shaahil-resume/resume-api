package com.shaahil.resumeapi.ai.ingest;

import java.util.List;

public record KnowledgeDocument(
        String section,
        String company,
        String role,
        String startDate,
        String endDate,
        List<String> skills,
        String docVersion,
        String body,
        List<String> followUps
) {

    public KnowledgeDocument {
        followUps = followUps == null ? List.of() : List.copyOf(followUps);
    }

    public KnowledgeDocument(String section, String company, String role, String startDate, String endDate,
                             List<String> skills, String docVersion, String body) {
        this(section, company, role, startDate, endDate, skills, docVersion, body, List.of());
    }
}
