package com.allergysafe.backend.repository;

import com.allergysafe.backend.model.SavedVenue;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SavedVenueRepository extends JpaRepository<SavedVenue, Long> {
  List<SavedVenue> findByUserIdOrderByCreatedAtDesc(Long userId);
  boolean existsByUserIdAndVenueKey(Long userId, String venueKey);
  Optional<SavedVenue> findByUserIdAndVenueKey(Long userId, String venueKey);
}
