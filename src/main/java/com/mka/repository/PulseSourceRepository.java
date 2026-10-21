package com.mka.repository;

import com.mka.entity.PulseSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PulseSourceRepository extends JpaRepository<PulseSource, Long> {

    Optional<PulseSource> findByFeedUrl(String feedUrl);

    boolean existsByFeedUrl(String feedUrl);

    List<PulseSource> findByIsActiveTrue();

    Page<PulseSource> findByIsActive(Boolean isActive, Pageable pageable);
}
