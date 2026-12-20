package pe.kiosko.catalog.product;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Query methods derivados del nombre:
 *   findBySku(sku)               → WHERE sku = ?
 *   findAllBySkuIn(skus)         → WHERE sku IN (?, ?, ...)
 *   findAllByActiveTrue(page)    → WHERE active = true  LIMIT ? OFFSET ?
 */
public interface ProductRepository extends JpaRepository<Product, UUID> {

    Optional<Product> findBySku(String sku);

    List<Product> findAllBySkuIn(Collection<String> skus);

    Page<Product> findAllByActiveTrue(Pageable pageable);

    boolean existsBySku(String sku);
}
