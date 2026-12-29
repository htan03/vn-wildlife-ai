package org.vnwildlife.backend;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.vnwildlife.backend.user.repository.UserRepository;
import org.vnwildlife.backend.user.service.UserService;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserRole;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.resource.ResourceUrlEncodingFilter;
import org.springframework.web.servlet.resource.ResourceUrlProvider;
import jakarta.servlet.Filter;

import java.util.Optional;
import java.util.UUID;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Chỉ cô lập database trong test; không thay đổi cấu hình kết nối của ứng dụng thật.
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration"
})
class BackendApplicationTests {

    @Autowired
    private ApplicationContext context;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private JdbcTemplate jdbc;

    // Module mới cũng dùng repository giả lập trong kiểm thử khởi động không có database.
    @MockitoBean
    private org.vnwildlife.backend.species.repository.SpeciesRepository speciesRepository;

    // Test không có datasource: thay service đóng góp bằng mock, không khởi tạo transaction/file thật.
    @MockitoBean
    private org.vnwildlife.backend.submission.service.SubmissionService submissionService;
    // Tương tự cho thông báo: thay cả service để không cần NotificationRepository (không có database).
    @MockitoBean
    private org.vnwildlife.backend.notification.service.NotificationService notificationService;
    // Cho nhật ký.
    @MockitoBean
    private org.vnwildlife.backend.diary.service.DiaryService diaryService;
    // Cho trang Tổng quan.
    @MockitoBean
    private org.vnwildlife.backend.dashboard.service.DashboardService dashboardService;
    // Cho hai bản đồ.
    @MockitoBean
    private org.vnwildlife.backend.map.service.MapService mapService;
    // Cho phiên refresh token.
    @MockitoBean
    private org.vnwildlife.backend.auth.service.RefreshSessionService refreshSessionService;

    private MockMvc mvc;
    private User currentUser;

    @BeforeEach
    void setUp() {
        // Render Thymeleaf và chạy bộ lọc bảo mật thật, repository vẫn được giả lập.
        mvc = MockMvcBuilders.webAppContextSetup((WebApplicationContext) context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        currentUser = new User("admin-page@example.com", "unused-test-hash", "Admin");
        ReflectionTestUtils.setField(currentUser, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(currentUser, "role", UserRole.ADMIN);
        when(userRepository.findById(currentUser.getId())).thenReturn(Optional.of(currentUser));
        when(dashboardService.getOverview()).thenReturn(
                new org.vnwildlife.backend.dashboard.dto.DashboardResponse(0, 0, 0, 0, java.util.List.of()));
    }

    @Test
    void contextLoads() {
        // Một chain cho JWT API, một chain giữ đăng nhập session của admin.
        assertNotNull(context.getBean("apiSecurityFilterChain", SecurityFilterChain.class));
        assertNotNull(context.getBean("securityFilterChain", SecurityFilterChain.class));
        assertNotNull(context.getBean(UserService.class));
        // Bảo đảm test khởi động ứng dụng không có datasource để truy cập dữ liệu thật.
        assertTrue(context.getBeansOfType(DataSource.class).isEmpty());
    }

    @Test
    void reportsUpWithoutAuthentication() throws Exception {
        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenReturn(1);

        mvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string("{\"status\":\"UP\"}"))
                .andExpect(header().doesNotExist("Set-Cookie"));

        verify(jdbc).queryForObject("SELECT 1", Integer.class);
    }

    @Test
    void reportsDownWithoutExposingDatabaseDetails() throws Exception {
        when(jdbc.queryForObject("SELECT 1", Integer.class))
                .thenThrow(new CannotGetJdbcConnectionException("Internal database error"));

        mvc.perform(get("/api/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string("{\"status\":\"DOWN\"}"))
                .andExpect(header().doesNotExist("Set-Cookie"));

        verify(jdbc).queryForObject("SELECT 1", Integer.class);
    }

    @Test
    void rendersUsersPageWithCsrfNavigationAndAllowedActions() throws Exception {
        mvc.perform(get("/admin/users").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/users"))
                .andExpect(content().string(allOf(
                        containsString("data-current-user-id=\"" + currentUser.getId() + "\""),
                        containsString("data-users-api=\"/api/admin/users\""),
                        containsString("name=\"_csrf\" content=\""),
                        containsString("href=\"/admin/users\""),
                        containsString("aria-current=\"page\""),
                        containsString("<strong>Người dùng</strong>"),
                        containsString("Thêm người dùng"), containsString("Khóa tài khoản"),
                        not(containsString("data-unavailable=\"Người dùng\"")),
                        not(containsString("Xóa")))));
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void protectsUsersPageAndPreservesDashboard() throws Exception {
        mvc.perform(get("/admin/users").accept(org.springframework.http.MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get("/admin/dashboard").session(authenticatedSession()))
                .andExpect(status().isOk()).andExpect(view().name("admin/dashboard"))
                .andExpect(content().string(containsString("<strong>Tổng quan</strong>")));
        ReflectionTestUtils.setField(currentUser, "role", UserRole.USER);
        mvc.perform(get("/admin/users").session(authenticatedSession())).andExpect(status().isForbidden());
    }

    @Test
    void servesUsersAssets() throws Exception {
        mvc.perform(get("/js/admin-users.js")).andExpect(status().isOk())
                .andExpect(content().string(containsString("_csrf_header")));
        mvc.perform(get("/css/admin-users.css")).andExpect(status().isOk())
                .andExpect(content().string(containsString(".users-dialog")));
    }

    @Test
    void versionsAndCachesOnlyPublicCssAndJs() throws Exception {
        var assetsMvc = MockMvcBuilders.webAppContextSetup((WebApplicationContext) context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class),
                        context.getBean(ResourceUrlEncodingFilter.class)).build();
        var provider = context.getBean(ResourceUrlProvider.class);
        String css = provider.getForLookupPath("/css/admin.css");
        String js = provider.getForLookupPath("/js/admin-ui.js");
        assertNotNull(css);
        assertNotNull(js);
        assertTrue(css.matches("/css/admin-[0-9a-f]{32}\\.css"), css);
        assertTrue(js.matches("/js/admin-ui-[0-9a-f]{32}\\.js"), js);
        assetsMvc.perform(get("/admin/login"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(content().string(allOf(containsString(css), containsString(js))));
        for (String link : java.util.List.of(css, js)) {
            assetsMvc.perform(get(link))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control",
                            allOf(containsString("max-age=3600"), containsString("public"), not(containsString("no-store")))));
        }
        assetsMvc.perform(get("/css/admin-00000000000000000000000000000000.css"))
                .andExpect(status().isNotFound());
    }

    private MockHttpSession authenticatedSession() {
        UserPrincipal principal = new UserPrincipal(currentUser);
        principal.eraseCredentials();
        var securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities()));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, securityContext);
        return session;
    }

}
