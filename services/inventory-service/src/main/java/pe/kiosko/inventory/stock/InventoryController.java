package pe.kiosko.inventory.stock;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.kiosko.inventory.stock.InventoryService.StockView;

/**
 * GET /api/inventory/{sku}   ver stock (público)
 * PUT /api/inventory/{sku}   { "available": 50 } reponer (ADMIN)
 */
@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private final InventoryService inventory;

    public InventoryController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/{sku}")
    public StockView get(@PathVariable String sku) {
        return inventory.get(sku);
    }

    @PutMapping("/{sku}")
    public StockView restock(@PathVariable String sku, @Valid @RequestBody RestockRequest request) {
        return inventory.restock(sku, request.available());
    }

    public record RestockRequest(@Min(0) @Max(100000) int available) {
    }
}
