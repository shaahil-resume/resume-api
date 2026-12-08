package com.shaahil.resumeapi.ai.chat;

import com.shaahil.resumeapi.ai.ingest.IngestionService;
import com.shaahil.resumeapi.ai.ingest.KnowledgeDocument;
import com.shaahil.resumeapi.ai.ingest.KnowledgeFileParser;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Guards the authored follow-up questions in the real knowledge files. */
class RealKnowledgeFollowUpsTest {

    private final List<KnowledgeDocument> documents =
            new KnowledgeFileParser().loadAll(IngestionService.DEFAULT_LOCATION);

    @Test
    void everyKnowledgeFileHasTwoOrThreeFollowUps() {
        assertThat(documents).isNotEmpty().allSatisfy(document -> assertThat(document.followUps())
                .as("follow-ups of %s %s %s", document.section(), document.company(), document.role())
                .hasSizeBetween(2, 3));
    }

    @Test
    void questionsAreUniqueAcrossFilesAndDifferentFromTheStarters() {
        Set<String> seen = new HashSet<>();
        ReplyTemplates.starterQuestions().forEach(question -> seen.add(question.toLowerCase(Locale.ROOT)));

        for (KnowledgeDocument document : documents) {
            for (String question : document.followUps()) {
                assertThat(seen.add(question.toLowerCase(Locale.ROOT)))
                        .as("duplicate question: %s", question).isTrue();
            }
        }
    }

    @Test
    void theCatalogBuildsFromTheRealFiles() {
        FollowUps catalog = FollowUps.from(documents, ReplyTemplates.starterQuestions());

        assertThat(catalog.bySourceKey()).hasSameSizeAs(documents);
        assertThat(catalog.starters("hello")).hasSize(3);
    }
}
