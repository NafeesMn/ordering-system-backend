package com.example.ordering.inventory.service;

import com.example.ordering.common.exception.ResourceNotFoundException;
import com.example.ordering.common.response.PageResponse;
import com.example.ordering.inventory.domain.Inventory;
import com.example.ordering.inventory.dto.InventoryResponse;
import com.example.ordering.inventory.dto.UpdateInventoryRequest;
import com.example.ordering.inventory.repository.InventoryRepository;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminInventoryService {

    private final InventoryRepository inventoryRepository;

    public AdminInventoryService(InventoryRepository inventoryRepository) {
        this.inventoryRepository = inventoryRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryResponse> findInventory(int page, int size, String search) {
        Page<Inventory> inventory = inventoryRepository.findAdminInventory(
            search == null ? "" : search.trim(),
            PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "product.name"))
        );
        return PageResponse.from(inventory.map(this::toResponse));
    }

    @Transactional
    public InventoryResponse replaceQuantity(UUID productPublicId, UpdateInventoryRequest request) {
        Inventory inventory = inventoryRepository.findDetailedForProduct(productPublicId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "INVENTORY_NOT_FOUND",
                "Inventory was not found for the product"
            ));
        inventory.replaceQuantity(request.quantity(), request.version());
        return toResponse(inventoryRepository.saveAndFlush(inventory));
    }

    private InventoryResponse toResponse(Inventory inventory) {
        return new InventoryResponse(
            inventory.getProduct().getPublicId(),
            inventory.getProduct().getName(),
            inventory.getProduct().getCategory().getPublicId(),
            inventory.getProduct().getCategory().getName(),
            inventory.getProduct().getStatus(),
            inventory.getQuantity(),
            inventory.getVersion(),
            inventory.getUpdatedAt()
        );
    }
}
