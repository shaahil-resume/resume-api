package com.shaahil.resumeapi.ai.chat;

import com.shaahil.resumeapi.ai.ingest.IngestionService;
import com.shaahil.resumeapi.ai.ingest.KnowledgeFileParser;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class FollowUpConfiguration {

    @Bean
    FollowUps followUps(KnowledgeFileParser parser) {
        return FollowUps.from(parser.loadAll(IngestionService.DEFAULT_LOCATION), ReplyTemplates.starterQuestions());
    }
}
