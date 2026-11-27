package co.ranikstore.catalog.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, String>,
        JpaSpecificationExecutor<ProductVariant> {

    Optional<ProductVariant> findBySkuIgnoreCase(String sku);

    List<ProductVariant> findAllByBaseProduct_Id(String baseProductId);

    List<ProductVariant> findAllByBaseProduct_IdOrderBySkuAsc(String baseProductId);
}
