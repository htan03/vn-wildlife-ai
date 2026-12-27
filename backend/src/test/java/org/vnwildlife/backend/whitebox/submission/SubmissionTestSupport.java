package org.vnwildlife.backend.whitebox.submission;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.function.Executable;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.diary.service.DiaryService;
import org.vnwildlife.backend.notification.service.NotificationService;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.repository.SpeciesRepository;
import org.vnwildlife.backend.submission.repository.SubmissionLocationRepository;
import org.vnwildlife.backend.submission.repository.SubmissionRepository;
import org.vnwildlife.backend.submission.service.SubmissionImageStorage;
import org.vnwildlife.backend.submission.service.imp.SubmissionServiceImpl;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Phần chuẩn bị dùng chung cho các test hộp trắng của SubmissionServiceImpl.
// Repository, nơi lưu ảnh, thông báo và nhật ký đều là mock: không khởi động Spring, không dùng database.
abstract class SubmissionTestSupport {
    static final UUID ADMIN_ID = UUID.fromString("aaaaaaaa-1234-4234-8234-123456789012");
    static final UUID SENDER_ID = UUID.fromString("bbbbbbbb-1234-4234-8234-123456789012");
    static final UUID SPECIES_A = UUID.fromString("eeeeeeee-1234-4234-8234-00000000000a");
    static final UUID SPECIES_B = UUID.fromString("eeeeeeee-1234-4234-8234-00000000000b");

    SubmissionRepository submissions;
    SubmissionLocationRepository locations;
    UserRepository users;
    SpeciesRepository species;
    SubmissionImageStorage images;
    NotificationService notifications;
    DiaryService diary;
    SubmissionServiceImpl service;
    User admin;
    User sender;
    private ValidatorFactory validatorFactory;

    @BeforeEach
    void createService() {
        submissions = mock(SubmissionRepository.class);
        locations = mock(SubmissionLocationRepository.class);
        users = mock(UserRepository.class);
        species = mock(SpeciesRepository.class);
        images = mock(SubmissionImageStorage.class);
        notifications = mock(NotificationService.class);
        diary = mock(DiaryService.class);
        validatorFactory = Validation.buildDefaultValidatorFactory();
        service = new SubmissionServiceImpl(submissions, locations, users, species, images, notifications, diary,
                validatorFactory.getValidator(), new FakeTransactions(), new BigDecimal("0.70"));

        admin = user(ADMIN_ID, "admin@vnwildlife.test", UserRole.ADMIN);
        sender = user(SENDER_ID, "user01@vnwildlife.test", UserRole.USER);
        when(users.findById(ADMIN_ID)).thenReturn(Optional.of(admin));
        when(users.findById(SENDER_ID)).thenReturn(Optional.of(sender));
    }

    @AfterEach
    void closeValidator() {
        validatorFactory.close();
    }

    static User user(UUID id, String email, UserRole role) {
        User user = new User(email, "$hash", "An");
        // id và role không có setter (do database và service quản lý) nên test gán bằng reflection.
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "role", role);
        return user;
    }

    static Species species(UUID id, String name) {
        Species species = new Species(name);
        ReflectionTestUtils.setField(species, "id", id);
        return species;
    }

    static ResponseStatusException assertError(HttpStatus status, String reason, Executable action) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class, action);
        assertEquals(status, error.getStatusCode());
        assertEquals(reason, error.getReason());
        return error;
    }

    // Giao dịch giả: không có database nhưng vẫn commit, rollback và gọi afterCompletion như thật.
    // Nhờ vậy test kiểm tra được việc xóa ảnh khi giao dịch bị hoàn tác.
    private static class FakeTransactions extends AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { }
        @Override protected void doRollback(DefaultTransactionStatus status) { }
    }
}
