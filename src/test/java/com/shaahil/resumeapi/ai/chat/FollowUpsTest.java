package com.shaahil.resumeapi.ai.chat;

import com.shaahil.resumeapi.ai.ingest.KnowledgeDocument;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class FollowUpsTest {

    private static final List<String> STARTERS = List.of("Start one?", "Start two?", "Start three?", "Start four?");

    private final FollowUps followUps = new FollowUps(Map.of(
            "a:none:none:0", List.of("A1?", "A2?", "A3?"),
            "b:none:none:0", List.of("B1?", "B2?"),
            "c:none:none:0", List.of("C1?")), STARTERS);

    @Test
    void takesOneQuestionFromEachChunkInRankOrderBeforeASecondFromAny() {
        assertThat(followUps.after("anything", List.of("b:none:none:0", "a:none:none:0", "c:none:none:0")))
                .containsExactly("B1?", "A1?", "C1?");
    }

    @Test
    void usesSecondQuestionsWhenFewerChunksHaveFollowUps() {
        assertThat(followUps.after("anything", List.of("a:none:none:0", "b:none:none:0")))
                .containsExactly("A1?", "B1?", "A2?");
    }

    @Test
    void neverReturnsMoreThanThree() {
        assertThat(followUps.after("anything", List.of("a:none:none:0")))
                .containsExactly("A1?", "A2?", "A3?");
    }

    @Test
    void leavesOutTheQuestionJustAskedIgnoringCaseAndPunctuation() {
        assertThat(followUps.after("  a1 ", List.of("a:none:none:0", "b:none:none:0")))
                .containsExactly("B1?", "A2?", "B2?");
    }

    @Test
    void skipsUnknownAndNullKeys() {
        java.util.ArrayList<String> keys = new java.util.ArrayList<>();
        keys.add(null);
        keys.add("unknown:none:none:0");
        keys.add("c:none:none:0");
        assertThat(followUps.after("anything", keys)).containsExactly("C1?");
    }

    @Test
    void fallsBackToStartersWhenNoChunkHasFollowUps() {
        assertThat(followUps.after("anything", List.of("unknown:none:none:0")))
                .containsExactly("Start one?", "Start two?", "Start three?");
        assertThat(followUps.after("anything", List.of())).hasSize(3);
    }

    @Test
    void startersLeaveOutTheQuestionJustAskedAndStopAtThree() {
        assertThat(followUps.starters("Start one?")).containsExactly("Start two?", "Start three?", "Start four?");
        assertThat(followUps.starters("hello")).containsExactly("Start one?", "Start two?", "Start three?");
    }

    @Test
    void noneOffersNothing() {
        assertThat(FollowUps.none().starters("hi")).isEmpty();
        assertThat(FollowUps.none().after("hi", List.of("a:none:none:0"))).isEmpty();
    }

    @Test
    void buildsTheCatalogFromDocumentsUsingTheChunkKey() {
        KnowledgeDocument withFollowUps = new KnowledgeDocument("experience", "Acme Corp", "Example Engineer",
                "2020-01", "2021-12", List.of(), "1", "body", List.of("What did you do at Acme?"));
        KnowledgeDocument without = new KnowledgeDocument("skills", null, null, null, null, List.of(), "1", "body");

        FollowUps catalog = FollowUps.from(List.of(withFollowUps, without), STARTERS);

        assertThat(catalog.bySourceKey())
                .containsOnlyKeys("experience:acme-corp:example-engineer:0")
                .containsEntry("experience:acme-corp:example-engineer:0", List.of("What did you do at Acme?"));
    }

    @Test
    void rejectsQuestionsThatCouldBreakTheEventStream() {
        assertThatIllegalArgumentException().isThrownBy(() -> new FollowUps(Map.of("k", List.of(" ")), List.of()));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FollowUps(Map.of("k", List.of("two\nlines")), List.of()))
                .withMessageContaining("line break");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FollowUps(Map.of(), List.of("x".repeat(FollowUps.MAX_LENGTH + 1))))
                .withMessageContaining("longer than");
    }
}
