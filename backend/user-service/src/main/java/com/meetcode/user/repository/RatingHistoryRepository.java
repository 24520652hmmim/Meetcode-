package com.meetcode.user.repository;
import com.meetcode.user.domain.RatingHistory;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.repository.Repository;
public interface RatingHistoryRepository extends Repository<RatingHistory, UUID> {
    Page<RatingHistory> findByUserId(UUID userId, Pageable pageable);
}
