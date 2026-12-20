package pe.kiosko.auth.admin;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pe.kiosko.auth.common.ApiException;
import pe.kiosko.auth.user.User;
import pe.kiosko.auth.user.UserRepository;

/**
 * ENDPOINTS DE ADMINISTRACIÓN (solo rol ADMIN; la regla está en SecurityConfig).
 * GET  /api/auth/admin/users?page=0&size=20
 * POST /api/auth/admin/users/{id}/unlock
 *
 * Para un ejemplo tan pequeño, el controller usa el repositorio directamente. En cuanto crezca la
 * lógica, lo correcto es moverla a un AdminService.
 */
@RestController
@RequestMapping("/api/auth/admin/users")
public class AdminController {

    private final UserRepository users;
    private final Clock clock;

    public AdminController(UserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> list(@RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        // PageRequest.of(página, tamaño, orden): Spring Data agrega LIMIT/OFFSET al SQL.
        Page<User> result = users.findAll(PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100),
                Sort.by("createdAt").descending()));
        List<AdminUserResponse> content = result.getContent().stream().map(AdminUserResponse::from).toList();
        return new PageResponse<>(content, result.getNumber(), result.getSize(), result.getTotalElements());
    }

    @PostMapping("/{id}/unlock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void unlock(@PathVariable UUID id) {
        User user = users.findById(id).orElseThrow(() -> ApiException.notFound("Usuario no encontrado"));
        user.unlock(Instant.now(clock));
    }

    public record AdminUserResponse(UUID id, String email, String fullName, String role, boolean emailVerified,
                                    boolean twoFactorEnabled, boolean locked, Instant lockedUntil, Instant createdAt) {
        static AdminUserResponse from(User u) {
            Instant now = Instant.now();
            return new AdminUserResponse(u.getId(), u.getEmail(), u.getFullName(), u.getRole().name(),
                    u.isEmailVerified(), u.isTotpEnabled(), u.isLocked(now), u.getLockedUntil(), u.getCreatedAt());
        }
    }

    /** Respuesta paginada propia (estable y simple) en vez de serializar el objeto Page de Spring. */
    public record PageResponse<T>(List<T> content, int page, int size, long totalElements) {
    }
}
