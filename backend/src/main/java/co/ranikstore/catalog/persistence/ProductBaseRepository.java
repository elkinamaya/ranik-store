package co.ranikstore.catalog.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ProductBaseRepository extends JpaRepository<ProductBase, String>, JpaSpecificationExecutor<ProductBase> {

    List<ProductBase> findAllByOrderByNameAsc();

    List<ProductBase> findAllByCategory_IdOrderByNameAsc(String categoryId);

    List<ProductBase> findAllByActiveOrderByNameAsc(boolean active);

    List<ProductBase> findAllByCategory_IdAndActiveOrderByNameAsc(String categoryId, boolean active);
}
