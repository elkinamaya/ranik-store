package co.ranikstore.backup.persistence;

import co.ranikstore.backup.domain.BackupOperation;
import co.ranikstore.backup.domain.BackupStatus;
import co.ranikstore.backup.domain.BackupTriggerType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BackupHistoryRepository extends JpaRepository<BackupHistory, String> {

    List<BackupHistory> findAllByOrderByStartedAtDesc(Pageable pageable);

    Optional<BackupHistory> findFirstByOperationAndTriggerTypeAndStatusOrderByCompletedAtDesc(
            BackupOperation operation,
            BackupTriggerType triggerType,
            BackupStatus status);

    List<BackupHistory> findAllByOperationAndTriggerTypeAndStatusOrderByCompletedAtDesc(
            BackupOperation operation,
            BackupTriggerType triggerType,
            BackupStatus status,
            Pageable pageable);
}
