package co.ranikstore.catalog.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductCategoryRepository extends JpaRepository<ProductCategory, String> {

    Optional<ProductCategory> findByNameKey(String nameKey);

    List<ProductCategory> findAllByOrderByNameAsc();
}
