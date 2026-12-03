package br.com.ecommerce.repository;

import br.com.ecommerce.model.PurchaseOrder;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, String>, JpaSpecificationExecutor<PurchaseOrder> {

    @EntityGraph(attributePaths = {"items", "items.product", "deliveryAddress", "user"})
    List<PurchaseOrder> findByUserIdOrderByCreatedAtDesc(String userId);

    @EntityGraph(attributePaths = {"items", "items.product", "deliveryAddress", "user"})
    List<PurchaseOrder> findByUserId(String userId);

    @EntityGraph(attributePaths = {"items", "items.product", "deliveryAddress", "user"})
    Optional<PurchaseOrder> findWithDetailsById(String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from PurchaseOrder o where o.id = :id")
    Optional<PurchaseOrder> findByIdForUpdate(@Param("id") String id);
}
