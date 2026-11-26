package com.hanmadi.butler.core.eval;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.hanmadi.butler.core.eval.EvalEnums.Split;

public interface EvalQuestionRepository extends JpaRepository<EvalQuestion, Long> {

    Optional<EvalQuestion> findByCode(String code);

    List<EvalQuestion> findBySplitOrderById(Split split);
}
