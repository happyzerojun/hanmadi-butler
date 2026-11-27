-- 3차 검증(DEV3) 세트 추가(2026-11-27, 실험 E11). '가까운 오답' 근거 없음 조정용.
ALTER TABLE eval_question DROP CONSTRAINT IF EXISTS eval_question_split_check;
ALTER TABLE eval_question ADD CONSTRAINT eval_question_split_check CHECK (split IN ('TEST', 'DEV', 'DEV2', 'DEV3', 'HOLDOUT'));
ALTER TABLE eval_run DROP CONSTRAINT IF EXISTS eval_run_split_check;
ALTER TABLE eval_run ADD CONSTRAINT eval_run_split_check CHECK (split IN ('TEST', 'DEV', 'DEV2', 'DEV3', 'HOLDOUT'));
