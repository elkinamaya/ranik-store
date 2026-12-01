package co.ranikstore.storeconfig.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreProfileRepository extends JpaRepository<StoreProfile, String> {
    Optional<StoreProfile> findBySingletonKey(int singletonKey);
}
