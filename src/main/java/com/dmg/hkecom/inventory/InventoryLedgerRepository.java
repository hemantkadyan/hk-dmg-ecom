package com.dmg.hkecom.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InventoryLedgerRepository extends JpaRepository<InventoryLedgerEntry, Long> {

    List<InventoryLedgerEntry> findByInventoryItemIdOrderByCreatedAtDesc(Long inventoryItemId);
}
