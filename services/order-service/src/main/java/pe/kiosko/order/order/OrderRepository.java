package pe.kiosko.order.order;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * @EntityGraph(attributePaths = "items"): carga el pedido Y sus líneas en UNA sola consulta (JOIN).
 * Sin esto, recorrer las líneas dispararía otra consulta por pedido: el famoso problema "N+1".
 */
public interface OrderRepository extends JpaRepository<Order, UUID> {

    @EntityGraph(attributePaths = "items")
    Optional<Order> findWithItemsById(UUID id);

    Page<Order> findAllByUserId(UUID userId, Pageable pageable);
}
