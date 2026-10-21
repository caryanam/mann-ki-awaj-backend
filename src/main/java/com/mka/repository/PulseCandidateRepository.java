package com.mka.repository;

import com.mka.entity.PulseCandidate;
import com.mka.enums.PublicationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PulseCandidateRepository extends JpaRepository<PulseCandidate, Long> {

    Optional<PulseCandidate> findBySourceUrlHash(String sourceUrlHash);

    boolean existsBySourceUrlHash(String sourceUrlHash);

    Page<PulseCandidate> findByStatus(PublicationStatus status, Pageable pageable);

    Page<PulseCandidate> findBySourceIdAndStatus(Long sourceId, PublicationStatus status, Pageable pageable);

    long countByStatus(PublicationStatus status);

    @Query("SELECT c FROM PulseCandidate c WHERE (:status IS NULL OR c.status = :status) " +
            "AND (:sourceId IS NULL OR c.source.id = :sourceId) " +
            "AND (:category IS NULL OR c.category = :category OR (c.category IS NULL AND c.source.category = :category)) " +
            "ORDER BY c.createdAt DESC")
    Page<PulseCandidate> findAdminCandidates(
            @Param("status") PublicationStatus status,
            @Param("sourceId") Long sourceId,
            @Param("category") String category,
            Pageable pageable);

    default Page<PulseCandidate> findAdminCandidates(
            PublicationStatus status,
            Long sourceId,
            Pageable pageable) {
        return findAdminCandidates(status, sourceId, null, pageable);
    }

    @Query("SELECT COALESCE(c.category, c.source.category, 'GENERAL_NEWS'), COUNT(c) " +
            "FROM PulseCandidate c " +
            "WHERE (:status IS NULL OR c.status = :status) " +
            "AND (:sourceId IS NULL OR c.source.id = :sourceId) " +
            "GROUP BY COALESCE(c.category, c.source.category, 'GENERAL_NEWS')")
    java.util.List<Object[]> countCandidatesByCategory(
            @Param("status") PublicationStatus status,
            @Param("sourceId") Long sourceId);

    @Query("SELECT COUNT(c) FROM PulseCandidate c WHERE (:status IS NULL OR c.status = :status) AND (:sourceId IS NULL OR c.source.id = :sourceId)")
    long countAdminCandidates(
            @Param("status") PublicationStatus status,
            @Param("sourceId") Long sourceId);
}
