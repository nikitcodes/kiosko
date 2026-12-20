package pe.kiosko.inventory.stock;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockItemRepository extends JpaRepository<StockItem, String> {

    /**
     * Bloquea (SELECT ... FOR UPDATE) las filas de stock de estos SKU hasta el fin de la transacción.
     * Así dos pedidos simultáneos por el último café NO pueden reservarlo ambos: el segundo espera
     * a que el primero termine y luego ve available = 0.
     *
     * ORDER BY sku: siempre bloqueamos en el MISMO orden. Si el pedido 1 bloqueara A→B y el pedido 2
     * B→A, cada uno esperaría al otro para siempre (DEADLOCK). Ordenar lo evita.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from StockItem s where s.sku in :skus order by s.sku")
    List<StockItem> lockBySkus(@Param("skus") Collection<String> skus);
}
