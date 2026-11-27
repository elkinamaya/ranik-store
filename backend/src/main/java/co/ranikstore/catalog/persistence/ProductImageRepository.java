package co.ranikstore.catalog.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductImageRepository extends JpaRepository<ProductImage, String> {

    List<ProductImage> findAllByBaseProduct_IdOrderByDisplayOrderAsc(String baseProductId);
}
