package com.hospitality.room.repository;

import com.hospitality.room.entity.StockMovement;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    @Query("select m from StockMovement m where m.item.id = :itemId order by m.occurredAt desc")
    List<StockMovement> findByItemIdOrderByOccurredAtDesc(@Param("itemId") Long itemId);

    @Modifying
    @Query("delete from StockMovement m where m.item.id = :itemId")
    void deleteByItemId(@Param("itemId") Long itemId);

    /** True if any movement already carries this exact reason (used for idempotent check-out deductions). */
    boolean existsByReason(String reason);

    /** Signed sum of an item's movements of one type since a point in time; null when there are none. */
    @Query("select sum(m.quantity) from StockMovement m "
            + "where m.item.id = :itemId and m.type = :type and m.occurredAt >= :since")
    Long sumQuantitySince(@Param("itemId") Long itemId,
                          @Param("type") StockMovement.MovementType type,
                          @Param("since") Instant since);
}
