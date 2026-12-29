package org.vnwildlife.backend.species.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.enums.AnimalGroup;
import java.util.*;

public interface SpeciesRepository extends JpaRepository<Species, UUID> {
    // EXISTS tránh nhân bản kết quả khi một loài có nhiều tên địa phương khớp từ khóa.
    // Pageable quyết định số trang, kích thước và thứ tự; Page chứa thêm tổng số kết quả.
    @Query("""
            select s from Species s
            where (:active is null or s.active = :active)
              and (:animalGroup is null or s.animalGroup = :animalGroup)
              and (:keyword is null or lower(s.displayName) like :keyword escape '!'
                or lower(s.scientificName) like :keyword escape '!'
                or lower(s.modelClassCode) like :keyword escape '!'
                or exists (select n from Species s2 join s2.localNames n
                           where s2.id = s.id and lower(n) like :keyword escape '!'))
            """)
    // Không truyền nhóm thì lấy tất cả; truyền UNKNOWN chỉ lấy các mục chưa phân loại.
    Page<Species> search(@Param("keyword") String keyword, @Param("active") Boolean active,
                         @Param("animalGroup") AnimalGroup animalGroup, Pageable pageable);

    Optional<Species> findByIdAndActiveTrue(UUID id);

    // Đối chiếu chính xác mã mô hình, không lấy thứ tự danh sách làm chỉ số lớp.
    Optional<Species> findByModelClassCode(String modelClassCode);

    List<Species> findByActiveTrueAndModelClassCodeIsNotNullOrderByModelClassCodeAsc();

    @Transactional(readOnly = true)
    boolean existsByCoverImageKey(String key);

    @Transactional(readOnly = true)
    boolean existsByCoverImageKeyAndActiveTrue(String key);

    // Khóa hàng trong transaction ghi: các thao tác sửa/thay ảnh cùng một mục phải lần lượt thực hiện.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Species s where s.id = :id")
    Optional<Species> findForUpdate(@Param("id") UUID id);

    // Ô chọn "Loài xác nhận" trên trang duyệt đóng góp: mọi loài đang hoạt động, sắp theo tên.
    List<Species> findByActiveTrueOrderByDisplayNameAsc();
}
