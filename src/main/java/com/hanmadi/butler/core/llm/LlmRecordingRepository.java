package com.hanmadi.butler.core.llm;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LlmRecordingRepository extends JpaRepository<LlmRecording, Long> {

    Optional<LlmRecording> findFirstByInputHashOrderByIdDesc(String inputHash);

    Optional<LlmRecording> findByScenarioKeyAndInputHash(String scenarioKey, String inputHash);
}
