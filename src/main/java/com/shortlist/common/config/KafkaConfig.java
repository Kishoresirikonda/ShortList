package com.shortlist.common.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortlist.resume.ResumeParsingException;
import com.shortlist.resume.ResumeParsingService;
import com.shortlist.resume.ResumeUploadedEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

@Configuration
public class KafkaConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConfig.class);

    @Bean
    public NewTopic resumeUploadedTopic(
            @Value("${shortlist.kafka.topic:resume.uploaded}") String topic,
            @Value("${shortlist.kafka.partitions:3}") int partitions) {
        return TopicBuilder.name(topic)
                .partitions(partitions)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic resumeUploadedDltTopic(
            @Value("${shortlist.kafka.dlt-topic:resume.uploaded.DLT}") String dltTopic,
            @Value("${shortlist.kafka.partitions:3}") int partitions) {
        return TopicBuilder.name(dltTopic)
                .partitions(partitions)
                .replicas(1)
                .build();
    }

    @Bean
    public CommonErrorHandler kafkaErrorHandler(
            KafkaTemplate<String, String> kafkaTemplate,
            ResumeParsingService resumeParsingService,
            ObjectMapper objectMapper,
            @Value("${shortlist.kafka.dlt-topic:resume.uploaded.DLT}") String dltTopic,
            @Value("${shortlist.kafka.retry.initial-interval-ms:200}") long initialIntervalMs,
            @Value("${shortlist.kafka.retry.multiplier:2.0}") double multiplier,
            @Value("${shortlist.kafka.retry.max-retries:2}") int maxRetries) {

        DeadLetterPublishingRecoverer dltRecoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, ex) -> new TopicPartition(dltTopic, record.partition()));

        ConsumerRecordRecoverer recoverer = (record, ex) -> {
            markResumeFailedSafely(record, ex, resumeParsingService, objectMapper);
            dltRecoverer.accept(record, ex);
        };

        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(maxRetries);
        backOff.setInitialInterval(initialIntervalMs);
        backOff.setMultiplier(multiplier);
        backOff.setMaxInterval(Math.max(initialIntervalMs * 4, 2000L));

        return new DefaultErrorHandler(recoverer, backOff);
    }

    private static void markResumeFailedSafely(
            ConsumerRecord<?, ?> record,
            Exception ex,
            ResumeParsingService resumeParsingService,
            ObjectMapper objectMapper) {
        try {
            Long resumeId = extractResumeId(record, objectMapper);
            if (resumeId != null) {
                String reason = extractHumanReadableReason(ex);
                resumeParsingService.markFailed(resumeId, reason);
                log.warn("Marked resumeId={} FAILED after retries exhausted ({})",
                        resumeId, ex.getClass().getSimpleName());
            }
        } catch (Exception markEx) {
            log.error("Failed to mark resume FAILED during DLT recovery ({})",
                    markEx.getClass().getSimpleName());
        }
    }

    private static Long extractResumeId(ConsumerRecord<?, ?> record, ObjectMapper objectMapper) {
        if (record.value() instanceof String payload && !payload.isBlank()) {
            try {
                ResumeUploadedEvent event = objectMapper.readValue(payload, ResumeUploadedEvent.class);
                if (event.resumeId() != null) {
                    return event.resumeId();
                }
            } catch (Exception ignored) {
                // Fall back to key
            }
        }
        if (record.key() instanceof String key && !key.isBlank()) {
            try {
                return Long.parseLong(key.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static String extractHumanReadableReason(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof ResumeParsingException parsingEx
                    && parsingEx.getMessage() != null
                    && !parsingEx.getMessage().isBlank()) {
                return parsingEx.getMessage();
            }
            cursor = cursor.getCause();
        }
        return "Could not process resume after multiple attempts";
    }
}
