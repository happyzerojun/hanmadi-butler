package com.hanmadi.butler.core.ingest;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DocRepository extends JpaRepository<Doc, Long> {

    Optional<Doc> findByComplexIdAndDocNo(Long complexId, String docNo);

    List<Doc> findByComplexIdOrderByDocNo(Long complexId);
}
