package pe.kiosko.inventory.stock;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReservationRepository extends JpaRepository<Reservation, UUID> {

    boolean existsByOrderId(UUID orderId);

    List<Reservation> findAllByOrderIdAndStatus(UUID orderId, ReservationStatus status);
}
