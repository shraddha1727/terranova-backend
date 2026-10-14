package com.terranova.security;

import com.terranova.controller.AdminController;
import com.terranova.controller.BookingController;
import com.terranova.controller.PublicController;
import com.terranova.controller.StationController;
import com.terranova.dto.response.ReportResponses.DashboardResponse;
import com.terranova.model.Role;
import com.terranova.model.User;
import com.terranova.repository.UserRepository;
import com.terranova.service.BookingService;
import com.terranova.service.ChargingPointService;
import com.terranova.service.ChargingSessionService;
import com.terranova.service.InvoiceService;
import com.terranova.service.ComplaintService;
import com.terranova.service.FeedbackService;
import com.terranova.service.PaymentService;
import com.terranova.service.ReportService;
import com.terranova.service.StationService;
import com.terranova.service.UserAdminService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Verifies URL security rules and the contract error JSON without needing MongoDB. */
@WebMvcTest(controllers = {AdminController.class, StationController.class, BookingController.class,
        PublicController.class})
@Import({SecurityConfig.class, SecurityErrorWriter.class, JwtService.class})
class SecurityWebMvcTest {

    @Autowired MockMvc mvc;
    @Autowired JwtService jwtService;

    @MockitoBean UserRepository userRepository;
    @MockitoBean ReportService reportService;
    @MockitoBean StationService stationService;
    @MockitoBean ChargingPointService chargingPointService;
    @MockitoBean UserAdminService userAdminService;
    @MockitoBean BookingService bookingService;
    @MockitoBean PaymentService paymentService;
    @MockitoBean ComplaintService complaintService;
    @MockitoBean FeedbackService feedbackService;
    @MockitoBean ChargingSessionService chargingSessionService;
    @MockitoBean InvoiceService invoiceService;

    private String userToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        User user = user("u1", "user@terranova.com", Role.USER);
        User admin = user("a1", "admin@terranova.com", Role.ADMIN);
        when(userRepository.findById("u1")).thenReturn(Optional.of(user));
        when(userRepository.findById("a1")).thenReturn(Optional.of(admin));
        userToken = jwtService.generateToken(user);
        adminToken = jwtService.generateToken(admin);
        when(reportService.dashboard()).thenReturn(new DashboardResponse(
                1, 1, 1, 1, 1, 1, 0, 0.0, 0, 0, Map.of(), List.of()));
        when(stationService.search(any(), any(), any(), any(), any())).thenReturn(List.of());
    }

    private static User user(String id, String email, Role role) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setName(email);
        u.setRole(role);
        u.setActive(true);
        return u;
    }

    @Test
    void adminApiWithoutTokenIs401WithContractBody() throws Exception {
        mvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void invalidTokenIs401() throws Exception {
        mvc.perform(get("/api/bookings/my").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void userHittingAdminApiIs403() throws Exception {
        mvc.perform(get("/api/admin/dashboard").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    @Test
    void adminCanReachAdminApi() throws Exception {
        mvc.perform(get("/api/admin/dashboard").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers").value(1));
    }

    @Test
    void deactivatedUserTokenIsRejected() throws Exception {
        User inactive = user("u1", "user@terranova.com", Role.USER);
        inactive.setActive(false);
        when(userRepository.findById("u1")).thenReturn(Optional.of(inactive));
        mvc.perform(get("/api/bookings/my").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void stationsArePublic() throws Exception {
        mvc.perform(get("/api/stations"))
                .andExpect(status().isOk());
    }

    @Test
    void keepAlivePingIsPublic() throws Exception {
        mvc.perform(get("/api/public/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"))
                .andExpect(jsonPath("$.time").isNotEmpty());
    }

    @Test
    void creatingBookingRequiresAuth() throws Exception {
        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validationErrorsIncludeDetailsMap() throws Exception {
        mvc.perform(post("/api/bookings")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\": 10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.details.pointId").exists())
                .andExpect(jsonPath("$.details.startTime").exists())
                .andExpect(jsonPath("$.details.durationMinutes").exists());
    }

    @Test
    void corsPreflightAllowsLanOrigin() throws Exception {
        mvc.perform(options("/api/bookings")
                        .header("Origin", "http://192.168.1.42:8081")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Authorization, Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://192.168.1.42:8081"));
    }

    @Test
    void corsRejectsUnknownOrigin() throws Exception {
        mvc.perform(options("/api/bookings")
                        .header("Origin", "http://evil.example.com")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }
}
