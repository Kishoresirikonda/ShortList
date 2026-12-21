package com.shortlist.resume;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class ResumeUploadedConsumer {

    public static final String LISTENER_ID = "resume-uploaded-consumer";

    private static final Logger log = LoggerFactory.getLogger(ResumeUploadedConsumer.class);

    private final ResumeParsingService resumeParsingService;
    private final ObjectMapper objectMapper;

    public ResumeUploadedConsumer(ResumeParsingService resumeParsingService, ObjectMapper objectMapper) {
        this.resumeParsingService = resumeParsingService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(
            id = LISTENER_ID,
            topics = "${shortlist.kafka.topic:resume.uploaded}",
            groupId = "${spring.kafka.consumer.group-id:shortlist-resume-parser}")
    public void onMessage(String payload) throws JsonProcessingException {
        ResumeUploadedEvent event = objectMapper.readValue(payload, ResumeUploadedEvent.class);
        if (event.resumeId() == null) {
            throw new ResumeParsingException("Missing resumeId in uploaded event");
        }
        log.info("Processing uploaded event resumeId={}", event.resumeId());
        resumeParsingService.parseResume(event.resumeId());
    }
}
