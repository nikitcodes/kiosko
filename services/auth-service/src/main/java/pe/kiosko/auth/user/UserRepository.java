package pe.kiosko.auth.user;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * REPOSITORIO DE USUARIOS (acceso a la tabla users).
 *
 * Es solo una INTERFAZ: Spring Data JPA genera la implementación al arrancar.
 * JpaRepository<User, UUID> ya trae save(), findById(), findAll(Pageable), delete()...
 *
 * "Query methods": Spring lee el NOMBRE del método y arma el SQL.
 *   findByEmail(email)  →  SELECT * FROM users WHERE email = ?
 *   existsByEmail(...)  →  SELECT count(*) > 0 FROM users WHERE email = ?
 * Optional<User> obliga a quien llama a manejar el caso "no existe" (evita NullPointerException).
 */
public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByRole(Role role);
}
