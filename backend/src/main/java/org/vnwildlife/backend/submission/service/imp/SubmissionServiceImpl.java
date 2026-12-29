package org.vnwildlife.backend.submission.service.imp;

import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.vnwildlife.backend.media.ImageStore.StoredImage;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.notification.service.NotificationService;
import org.vnwildlife.backend.species.dto.SpeciesOption;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.repository.SpeciesRepository;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.dto.*;
import org.vnwildlife.backend.submission.entity.*;
import org.vnwildlife.backend.submission.repository.*;
import org.vnwildlife.backend.submission.service.*;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.*;
import org.vnwildlife.backend.user.repository.UserRepository;
import java.io.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.vnwildlife.backend.diary.service.DiaryService;

@Service
public class SubmissionServiceImpl implements SubmissionService {
    private final SubmissionRepository submissions;
    private final SubmissionLocationRepository locations;
    private final UserRepository users;
    private final SpeciesRepository species;
    private final SubmissionImageStorage images;
    private final Validator validator;
    private final BigDecimal minimumConfidence;
    private final TransactionTemplate writes;
    private final TransactionTemplate reads;
    private final NotificationService notificationService;
    private final DiaryService diaryService;

    public SubmissionServiceImpl(SubmissionRepository submissions, SubmissionLocationRepository locations,
                                 UserRepository users, SpeciesRepository species, SubmissionImageStorage images,
                                 NotificationService notificationService,
                                 DiaryService diaryService,
                                 Validator validator, PlatformTransactionManager transactionManager,
                                 @Value("${app.submissions.minimum-confidence:0.70}") BigDecimal minimumConfidence) {
        this.submissions = submissions;
        this.locations = locations;
        this.users = users;
        this.species = species;
        this.images = images;
        this.notificationService = notificationService;
        this.diaryService = diaryService;
        this.validator = validator;
        if (minimumConfidence.compareTo(BigDecimal.ZERO) < 0 || minimumConfidence.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("app.submissions.minimum-confidence phải lớn hơn 0 và nhỏ hơn 1");
        }
        this.minimumConfidence = minimumConfidence;
        writes = new TransactionTemplate(transactionManager);
        // Lỗi unique phải rollback xong giao dịch tạo trước khi mở giao dịch
        writes.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        reads = new TransactionTemplate(transactionManager);
        reads.setReadOnly(true);
        reads.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public SubmissionResponse create(UUID authenticatedUserId, CreateSubmissionRequest request, MultipartFile image) {
        return createWithResult(authenticatedUserId, request, image).submission();
    }

    @Override
    public CreationResult createWithResult(UUID authenticatedUserId, CreateSubmissionRequest request, MultipartFile image) {
        reads.execute(status -> activeUser(authenticatedUserId, false));
        validate(request);
        var prepared = images.prepare(image);
        String metadataSha256 = metadataHash(request);
        try {
            return writes.execute(transaction -> {
                User sender = activeUser(authenticatedUserId, false);
                var existing = submissions.findByUser_IdAndClientSubmissionId(authenticatedUserId, request.clientSubmissionId());
                if (existing.isPresent()) return replay(existing.get(), request, prepared.originalSha256(), metadataSha256);
                if (request.confidence().compareTo(minimumConfidence) < 0) {
                    throw badRequest("Điểm tin cậy phải đạt ngưỡng nhận đóng góp " + minimumConfidence.toPlainString());
                }
                Species predicted = species.findByModelClassCode(request.modelClassCode())
                        .filter(Species::isActive).orElseThrow(() -> badRequest("Mã lớp mô hình không tồn tại hoặc loài đã ngừng hiển thị"));
                String imageKey = images.store(prepared);
                // DB không rollback filesystem. Chỉ dọn file do giao dịch này tạo khi giao dịch không commit.
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) images.delete(imageKey);
                    }
                });
                Submission submission = new Submission();
                submission.setClientSubmissionId(request.clientSubmissionId());
                submission.setUser(sender);
                submission.setPredictedSpecies(predicted);
                submission.setConfidence(finite(request.confidence()));
                submission.setModelVersion(request.modelVersion().strip());
                submission.setCapturedAt(request.capturedAt());
                submission.setImageKey(imageKey);
                submission.setImageSha256(prepared.originalSha256());
                submission.setMetadataSha256(metadataSha256);
                submission.setStatus(SubmissionStatus.PENDING_REVIEW);
                submission.setConfirmedSpecies(null);
                submissions.saveAndFlush(submission);
                if (request.location() != null) {
                    var metadata = request.location();
                    SubmissionLocation location = new SubmissionLocation();
                    location.setSubmission(submission);
                    location.setLatitude(finite(metadata.latitude()));
                    location.setLongitude(finite(metadata.longitude()));
                    location.setAccuracyMeters(metadata.accuracyMeters() == null ? null : finite(metadata.accuracyMeters()));
                    location.setRecordedAt(metadata.recordedAt());
                    locations.saveAndFlush(location);
                }
                return new CreationResult(response(submission, false), true);
            });
        } catch (DataIntegrityViolationException exception) {
            // Đây là giao dịch mới, không phải tiếp tục truy vấn trong transaction đã rollback-only.
            return reads.execute(transaction -> {
                activeUser(authenticatedUserId, false);
                var winner = submissions.findByUser_IdAndClientSubmissionId(authenticatedUserId, request.clientSubmissionId());
                if (winner.isEmpty()) throw exception;
                return replay(winner.get(), request, prepared.originalSha256(), metadataSha256);
            });
        }
    }

    private CreationResult replay(Submission existing, CreateSubmissionRequest request, String imageHash, String metadataHash) {
        boolean sameMetadata = existing.getMetadataSha256() != null ? existing.getMetadataSha256().equals(metadataHash)
                : matchesLegacyMetadata(existing, request);
        if (!existing.getImageSha256().equals(imageHash) || !sameMetadata) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "clientSubmissionId đã được dùng với ảnh hoặc metadata khác");
        }
        return new CreationResult(response(existing, false), false);
    }

    private void validate(CreateSubmissionRequest request) {
        if (request == null) throw badRequest("Thiếu metadata");
        var violations = validator.validate(request);
        if (!violations.isEmpty()) throw badRequest(violations.iterator().next().getMessage());
        // Không dựng danh sách modelVersion được xác minh khi project chưa có registry phiên bản mô hình.
        if (request.modelVersion().chars().anyMatch(Character::isISOControl)) throw badRequest("Phiên bản mô hình không được chứa ký tự điều khiển");
        finite(request.confidence());
        if (request.location() != null) {
            finite(request.location().latitude());
            finite(request.location().longitude());
            if (request.location().accuracyMeters() != null) finite(request.location().accuracyMeters());
        }
    }

    private double finite(BigDecimal value) {
        double converted = value.doubleValue();
        if (!Double.isFinite(converted)) throw badRequest("Giá trị số vượt phạm vi cho phép");
        return converted;
    }

    private String metadataHash(CreateSubmissionRequest request) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                // Ghi có độ dài để không nhầm dấu phân cách trong chuỗi. stripTrailingZeros bỏ khác biệt 0.87/0.870.
                output.writeUTF(request.modelVersion().strip());
                output.writeUTF(request.modelClassCode());
                output.writeUTF(request.capturedAt().toString());
                output.writeUTF(request.confidence().stripTrailingZeros().toString());
                output.writeBoolean(request.location() != null);
                if (request.location() != null) {
                    var location = request.location();
                    output.writeUTF(location.latitude().stripTrailingZeros().toString());
                    output.writeUTF(location.longitude().stripTrailingZeros().toString());
                    output.writeBoolean(location.accuracyMeters() != null);
                    if (location.accuracyMeters() != null) output.writeUTF(location.accuracyMeters().stripTrailingZeros().toString());
                    output.writeUTF(location.recordedAt().toString());
                }
            }
            return SubmissionImageStorage.sha256(bytes.toByteArray());
        } catch (IOException exception) { throw badRequest("Metadata quá dài hoặc không hợp lệ"); }
    }

    private boolean matchesLegacyMetadata(Submission existing, CreateSubmissionRequest request) {
        // Hỗ trợ dữ liệu trước khi có fingerprint, đối chiếu theo độ chính xác Double/timestamp đã lưu.
        if (!Objects.equals(existing.getModelVersion(), request.modelVersion().strip())
                || !Objects.equals(existing.getPredictedSpecies().getModelClassCode(), request.modelClassCode())
                || Double.compare(existing.getConfidence(), finite(request.confidence())) != 0
                || !sameStoredTime(existing.getCapturedAt(), request.capturedAt())) return false;
        var location = locations.findById(existing.getId()).orElse(null);
        var incoming = request.location();
        if (location == null || incoming == null) return location == null && incoming == null;
        return Double.compare(location.getLatitude(), finite(incoming.latitude())) == 0
                && Double.compare(location.getLongitude(), finite(incoming.longitude())) == 0
                && Objects.equals(location.getAccuracyMeters(), incoming.accuracyMeters() == null ? null : finite(incoming.accuracyMeters()))
                && sameStoredTime(location.getRecordedAt(), incoming.recordedAt());
    }

    private boolean sameStoredTime(Instant stored, Instant incoming) {
        return stored.equals(incoming) || stored.equals(incoming.plusNanos(500).truncatedTo(ChronoUnit.MICROS));
    }

    // App: danh sách đóng góp của chính người đăng nhập (lọc theo user_id lấy từ JWT).
    @Override
    public Page<SubmissionResponse> getMySubmissions(UUID userId, Pageable pageable) {
        return reads.execute(status -> {
            activeUser(userId, false);
            return submissions.findByUser_Id(userId, page(pageable)).map(item -> response(item, false));
        });
    }

    // App: chi tiết một đóng góp của mình; của người khác -> 404 (owned dùng findByIdAndUser_Id).
    @Override
    public SubmissionResponse getMySubmission(UUID userId, UUID submissionId) {
        return reads.execute(status -> {
            activeUser(userId, false);
            return response(owned(userId, submissionId), false);
        });
    }

    // Hàng chờ dạng rút gọn (không có thông tin người gửi/vị trí).
    @Override
    public Page<SubmissionResponse> getPendingSubmissions(UUID adminId, Pageable pageable) {
        return reads.execute(status -> {
            activeUser(adminId, true);
            return submissions.findByStatus(SubmissionStatus.PENDING_REVIEW, page(pageable)).map(item -> response(item, true));
        });
    }

    // API admin: hàng chờ, giữ nguyên thứ tự cũ (mới gửi lên đầu) để không đổi hành vi của API đang có.
    @Override
    public Page<AdminSubmissionResponse> getPendingAdminSubmissions(UUID adminId, Pageable pageable) {
        return reads.execute(status -> {
            activeUser(adminId, true);
            return adminPage(submissions.findByStatus(SubmissionStatus.PENDING_REVIEW, page(pageable)));
        });
    }

    // Trang web admin lọc theo trạng thái. Mỗi tab có thứ tự riêng (xem orderFor).
    @Override
    public Page<AdminSubmissionResponse> getAdminSubmissions(UUID adminId, SubmissionStatus status, Pageable pageable) {
        if (status == null) throw badRequest("Thiếu trạng thái cần lọc");
        return reads.execute(tx -> {
            activeUser(adminId, true);
            return adminPage(submissions.findByStatus(status, page(pageable, orderFor(status))));
        });
    }

    // Thứ tự theo tab:
    // - Chờ xem xét: mới gửi đứng trước (REQ-17), giống API hàng chờ.
    // - Đã duyệt / Đã từ chối: vừa quyết định đứng trước (admin thường tra lại các quyết định gần đây).
    // id là tiêu chí phụ để thứ tự luôn cố định khi hai dòng trùng thời điểm (phân trang không lặp/mất dòng).
    private Sort orderFor(SubmissionStatus status) {
        return status == SubmissionStatus.PENDING_REVIEW
                ? Sort.by(Sort.Direction.DESC, "submittedAt", "id")
                : Sort.by(Sort.Direction.DESC, "reviewedAt", "id");
    }

    // Trang chi tiết admin: mọi trạng thái đều xem được (để tra lại quyết định cũ).
    @Override
    public AdminSubmissionResponse getAdminSubmission(UUID adminId, UUID submissionId) {
        return reads.execute(status -> {
            activeUser(adminId, true);
            return adminResponse(submissions.findById(submissionId).orElseThrow(this::notFound));
        });
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public StoredImage getMyImage(UUID userId, UUID submissionId) {
        String key = reads.execute(status -> {
            activeUser(userId, false);
            return owned(userId, submissionId).getImageKey();
        });
        // Chỉ tải byte ảnh sau khi transaction kiểm tra quyền và lấy key đã kết thúc.
        return images.load(key);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public StoredImage getAdminImage(UUID adminId, UUID submissionId) {
        String key = reads.execute(status -> {
            activeUser(adminId, true);
            return submissions.findById(submissionId).orElseThrow(this::notFound).getImageKey();
        });
        return images.load(key);
    }

    @Override
    public List<SpeciesOption> getSpeciesOptions(UUID adminId) {
        return reads.execute(status -> {
            activeUser(adminId, true);
            return species.findByActiveTrueOrderByDisplayNameAsc().stream()
                    .map(SpeciesOption::from)
                    .toList();
        });
    }

    @Override
    public AdminSubmissionResponse approve(UUID adminId, UUID submissionId, UUID confirmedSpeciesId) {
        return writes.execute(status -> {
            // 1. Chỉ admin đang hoạt động
            User admin = activeUser(adminId, true);
            // 2. Khóa dòng: admin khác phải chờ (REQ-19)
            Submission submission = submissions.findForUpdate(submissionId).orElseThrow(this::notFound);

            // 3. Gửi lại đúng quyết định cũ -> trả kết quả cũ, không tạo thêm thông báo
            if (submission.getStatus() == SubmissionStatus.APPROVED
                    && submission.getConfirmedSpecies() != null
                    && submission.getConfirmedSpecies().getId().equals(confirmedSpeciesId)) {
                return adminResponse(submission);
            }
            // 4. Đã có quyết định khác -> 409 (E403)
            if (submission.getStatus() != SubmissionStatus.PENDING_REVIEW) {
                throw alreadyDecided();
            }

            // 5. Loài phải tồn tại và đang hoạt động -> sai thì 400 (E402)
            if (confirmedSpeciesId == null) {
                throw invalidSpecies();
            }
            Species confirmed = species.findByIdAndActiveTrue(confirmedSpeciesId)
                    .orElseThrow(this::invalidSpecies);

            // 6. Cùng người gửi + cùng ảnh + cùng loài đã được duyệt ở đóng góp khác -> 409 (E406)
            // Khóa người gửi TRƯỚC khi kiểm tra: hai admin duyệt hai đóng góp trùng nhau cùng lúc
            // thì người sau phải chờ người trước lưu xong, nên chắc chắn thấy bản đã duyệt.
            UUID senderId = submission.getUser().getId();
            users.findByIdForApproval(senderId);
            if (submissions.existsByUser_IdAndImageSha256AndConfirmedSpecies_IdAndStatus(
                    senderId, submission.getImageSha256(), confirmed.getId(), SubmissionStatus.APPROVED)) {
                throw new DuplicateApprovalException();
            }

            // 7. Ghi quyết định + tạo thông báo + tạo mục nhật ký trong cùng transaction
            submission.approve(confirmed, admin);
            notificationService.createForDecision(submission);
            diaryService.createForApproval(submission);
            return adminResponse(submission);
        });
    }

    @Override
    public AdminSubmissionResponse reject(UUID adminId, UUID submissionId, String reason) {
        return writes.execute(status -> {
            // 1. Chỉ admin đang hoạt động
            User admin = activeUser(adminId, true);

            // 2. Lý do 5-500 ký tự sau khi bỏ khoảng trắng đầu/cuối -> sai thì 400 (E401)
            String cleaned = reason == null ? "" : reason.strip();
            int length = cleaned.codePointCount(0, cleaned.length());
            if (length < 5 || length > 500) {
                throw invalidReason();
            }

            // 3. Khóa dòng: admin khác phải chờ (REQ-19)
            Submission submission = submissions.findForUpdate(submissionId).orElseThrow(this::notFound);

            // 4. Gửi lại đúng quyết định cũ (cùng lý do) -> trả kết quả cũ
            if (submission.getStatus() == SubmissionStatus.REJECTED
                    && cleaned.equals(submission.getRejectionReason())) {
                return adminResponse(submission);
            }
            // 5. Đã có quyết định khác -> 409 (E403)
            if (submission.getStatus() != SubmissionStatus.PENDING_REVIEW) {
                throw alreadyDecided();
            }

            // 6. Ghi quyết định + tạo thông báo trong cùng transaction (NFR-05)
            submission.reject(cleaned, admin);
            notificationService.createForDecision(submission);
            return adminResponse(submission);
        });
    }

    // Cửa kiểm tra đầu tiên của mọi hàm: tài khoản còn tồn tại (401), đang hoạt động (403),
    // và nếu administrator = true thì phải là ADMIN (403). Chặn cả khi phiên/token cũ vẫn còn hạn.
    private User activeUser(UUID id, boolean administrator) {
        if (id == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập");
        User user = users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Tài khoản không còn tồn tại"));
        if (user.getStatus() != UserStatus.ACTIVE) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản không còn hoạt động");
        if (administrator && user.getRole() != UserRole.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ quản trị viên được truy cập");
        return user;
    }

    // Phân trang mặc định: mới gửi lên đầu (dùng cho "Đóng góp của tôi" và các API cũ).
    private Pageable page(Pageable requested) {
        return page(requested, Sort.by(Sort.Direction.DESC, "submittedAt", "id"));
    }

    // Kiểm tra page/size rồi gắn thứ tự do SERVER chọn. Không dùng sort client gửi lên
    // (tránh sắp theo cột tùy ý/không có index). ID là khóa phụ khi thời điểm bằng nhau.
    private Pageable page(Pageable requested, Sort sort) {
        if (requested == null || requested.isUnpaged() || requested.getPageNumber() < 0 || requested.getPageSize() < 1 || requested.getPageSize() > 100) {
            throw badRequest("page phải >= 0, size từ 1 đến 100");
        }
        return PageRequest.of(requested.getPageNumber(), requested.getPageSize(), sort);
    }

    // Tìm đóng góp "của tôi": không có hoặc của người khác đều ra cùng một lỗi 404.
    private Submission owned(UUID userId, UUID id) {
        return submissions.findByIdAndUser_Id(id, userId).orElseThrow(this::notFound);
    }

    // Entity -> DTO chung. administrator quyết định đường dẫn ảnh: admin xem qua /api/admin/...,
    // người dùng qua /api/me/... (mỗi đường có kiểm tra quyền riêng).
    private SubmissionResponse response(Submission item, boolean administrator) {
        Species confirmed = item.getConfirmedSpecies();
        return new SubmissionResponse(item.getId(), item.getClientSubmissionId(), item.getModelVersion(),
                item.getPredictedSpecies().getId(), item.getPredictedSpecies().getDisplayName(), item.getConfidence(),
                confirmed == null ? null : confirmed.getId(), confirmed == null ? null : confirmed.getDisplayName(),
                item.getStatus(), item.getCapturedAt(), item.getSubmittedAt(),
                (administrator ? "/api/admin/submissions/" : "/api/me/submissions/") + item.getId() + "/image",
                item.getStatus() == SubmissionStatus.REJECTED ? item.getRejectionReason() : null);
    }

    private Page<AdminSubmissionResponse> adminPage(Page<Submission> page) {
        // Lấy vị trí của các dòng thuộc trang hiện tại trong một truy vấn, rồi giữ thứ tự gốc của Page.
        var ids = page.stream().map(Submission::getId).toList();
        Map<UUID, SubmissionLocation> locationsById = new HashMap<>();
        for (var location : locations.findAllById(ids)) {
            locationsById.put(location.getSubmissionId(), location);
        }
        return page.map(item -> adminResponse(item, locationsById.get(item.getId())));
    }

    // Entity -> DTO admin: thêm người gửi, vị trí GPS và thông tin quyết định.
    // Phải gọi trong transaction vì đọc các quan hệ LAZY (user, reviewedBy).
    private AdminSubmissionResponse adminResponse(Submission item) {
        return adminResponse(item, locations.findById(item.getId()).orElse(null));
    }

    private AdminSubmissionResponse adminResponse(Submission item, SubmissionLocation storedLocation) {
        var location = storedLocation == null ? null : new AdminSubmissionResponse.Location(
                storedLocation.getLatitude(), storedLocation.getLongitude(),
                storedLocation.getAccuracyMeters(), storedLocation.getRecordedAt());
        User reviewer = item.getReviewedBy(); // null khi còn chờ duyệt
        return new AdminSubmissionResponse(response(item, true), item.getUser().getId(), item.getUser().getEmail(),
                item.getUser().getDisplayName(), location,
                item.getRejectionReason(), reviewer == null ? null : reviewer.getDisplayName(), item.getReviewedAt());
    }

    // Hàm phụ tạo lỗi: trả về (không tự ném) để dùng được cả "throw notFound()" lẫn ".orElseThrow(this::notFound)".
    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đóng góp");
    }

    private ResponseStatusException badRequest(String detail) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, detail);
    }

    // E401: lý do từ chối sai độ dài
    private ResponseStatusException invalidReason() {
        return badRequest("Vui lòng nhập lý do từ chối (5 đến 500 ký tự)");
    }

    // E402: loài xác nhận không tồn tại hoặc đã bị ẩn
    private ResponseStatusException invalidSpecies() {
        return badRequest("Loài xác nhận không hợp lệ");
    }

    // E403: đóng góp đã có quyết định khác
    private ResponseStatusException alreadyDecided() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Đóng góp đã được xử lý; vui lòng tải lại");
    }
}
