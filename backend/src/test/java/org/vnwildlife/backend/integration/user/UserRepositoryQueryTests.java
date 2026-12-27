package org.vnwildlife.backend.integration.user;

import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;

import static org.junit.jupiter.api.Assertions.*;

class UserRepositoryQueryTests {
    @Test
    void validatesRepositoryQueriesWithoutDatabaseConnection() throws Exception {
        // Chỉ kiểm tra ánh xạ và biên dịch JPQL theo PostgreSQL, không mở kết nối hoặc chạy SQL.
        var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.hbm2ddl.auto", "none")
                .build();
        try (var factory = new MetadataSources(registry).addAnnotatedClass(User.class)
                .buildMetadata().buildSessionFactory();
             var entityManager = factory.createEntityManager()) {
            // Khởi tạo proxy để Spring Data xác thực cả tên phương thức suy diễn và @Query.
            assertNotNull(new JpaRepositoryFactory(entityManager).getRepository(UserRepository.class));
            String hql = UserRepository.class.getMethod("search", String.class, UserRole.class,
                    UserStatus.class, Pageable.class).getAnnotation(Query.class).value();
            var query = entityManager.createQuery(hql, User.class);
            assertDoesNotThrow(() -> query.setParameter("keyword", "%test%")
                    .setParameter("role", UserRole.USER).setParameter("status", UserStatus.ACTIVE));
            assertDoesNotThrow(() -> query.setParameter("keyword", null)
                    .setParameter("role", null).setParameter("status", null));
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
