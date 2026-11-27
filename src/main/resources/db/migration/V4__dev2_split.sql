-- 2차 검증(DEV2) 세트 추가(2026-11-27). E9 조정이 끝난 뒤 한 번만 측정하는 일반화 확인용.
ALTER TABLE eval_question DROP CONSTRAINT IF EXISTS eval_question_split_check;
ALTER TABLE eval_question ADD CONSTRAINT eval_question_split_check CHECK (split IN ('TEST', 'DEV', 'DEV2', 'HOLDOUT'));
ALTER TABLE eval_run DROP CONSTRAINT IF EXISTS eval_run_split_check;
ALTER TABLE eval_run ADD CONSTRAINT eval_run_split_check CHECK (split IN ('TEST', 'DEV', 'DEV2', 'HOLDOUT'));
