package com.shortlist.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shortlist.auth.User;
import com.shortlist.auth.UserRole;
import com.shortlist.parsing.ResumeParser;
import com.shortlist.resume.Resume;
import com.shortlist.resume.ResumeParsingException;
import com.shortlist.resume.ResumeParsingService;
import com.shortlist.resume.ResumeRepository;
import com.shortlist.resume.ResumeStatus;
import com.shortlist.resume.ResumeTextExtractor;
import com.shortlist.skill.SkillRepository;
import com.shortlist.storage.FileStorage;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

class OutboxAndIdempotencyUnitTest {

    @Test
    @SuppressWarnings("unchecked")
    void outboxPublisherMarksSentOnlyWhenKafkaAckSucceeds() {
        OutboxEventRepository repo = mock(OutboxEventRepository.class);
        KafkaTemplate<String, String> kafkaTemplate = mock(KafkaTemplate.class);
        OutboxPublisher publisher = new OutboxPublisher(repo, kafkaTemplate, 50);

        OutboxEvent ev1 = new OutboxEvent("resume.uploaded", "1", "{\"resumeId\":1}");
        OutboxEvent ev2 = new OutboxEvent("resume.uploaded", "2", "{\"resumeId\":2}");
        when(repo.findPendingForUpdate(50)).thenReturn(List.of(ev1, ev2));

        CompletableFuture<SendResult<String, String>> okFuture = CompletableFuture.completedFuture(null);
        CompletableFuture<SendResult<String, String>> failFuture = new CompletableFuture<>();
        failFuture.completeExceptionally(new RuntimeException("Broker unavailable"));

        when(kafkaTemplate.send("resume.uploaded", "1", "{\"resumeId\":1}")).thenReturn(okFuture);
        when(kafkaTemplate.send("resume.uploaded", "2", "{\"resumeId\":2}")).thenReturn(failFuture);

        publisher.publishPendingEvents();

        assertThat(ev1.getSentAt()).isNotNull();
        assertThat(ev2.getSentAt()).isNull();
    }

    @Test
    void resumeParsingServiceIsIdempotentWhenAlreadyParsed() throws Exception {
        ResumeRepository resumeRepo = mock(ResumeRepository.class);
        SkillRepository skillRepo = mock(SkillRepository.class);
        FileStorage storage = mock(FileStorage.class);
        ResumeTextExtractor extractor = mock(ResumeTextExtractor.class);
        ResumeParser parser = mock(ResumeParser.class);
        TransactionTemplate tx = mock(TransactionTemplate.class);

        Resume parsedResume = new Resume(new User("a@b.com", "h", UserRole.CANDIDATE), "cv.pdf", "uuid.pdf");
        ReflectionTestUtils.setField(parsedResume, "id", 42L);
        parsedResume.markParsed("Java developer", Map.of());
        when(resumeRepo.findById(42L)).thenReturn(Optional.of(parsedResume));

        ResumeParsingService service = new ResumeParsingService(
                resumeRepo, skillRepo, storage, extractor, parser, tx);

        service.parseResume(42L);

        verify(storage, never()).open(any());
        verify(extractor, never()).extractNormalizedText(any());
    }

    @Test
    void resumeParsingServiceThrowsResumeParsingExceptionOnBlankTextForRetryAndDlt() throws Exception {
        ResumeRepository resumeRepo = mock(ResumeRepository.class);
        SkillRepository skillRepo = mock(SkillRepository.class);
        FileStorage storage = mock(FileStorage.class);
        ResumeTextExtractor extractor = mock(ResumeTextExtractor.class);
        ResumeParser parser = mock(ResumeParser.class);
        TransactionTemplate tx = mock(TransactionTemplate.class);

        Resume pending = new Resume(new User("a@b.com", "h", UserRole.CANDIDATE), "blank.pdf", "uuid.pdf");
        ReflectionTestUtils.setField(pending, "id", 77L);
        when(resumeRepo.findById(77L)).thenReturn(Optional.of(pending));
        when(storage.open("uuid.pdf")).thenReturn(new ByteArrayInputStream(new byte[]{1, 2}));
        when(extractor.extractNormalizedText(any())).thenReturn("   ");

        ResumeParsingService service = new ResumeParsingService(
                resumeRepo, skillRepo, storage, extractor, parser, tx);

        assertThatThrownBy(() -> service.parseResume(77L))
                .isInstanceOf(ResumeParsingException.class)
                .hasMessageContaining("No extractable text");
        assertThat(pending.getStatus()).isEqualTo(ResumeStatus.PENDING);
    }
}
